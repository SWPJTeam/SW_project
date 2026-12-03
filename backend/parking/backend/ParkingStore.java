package parking.backend;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ParkingStore {

    private static final double EV_DISCOUNT_RATE = 0.50;
    private static final long TRUNCATE_UNIT_WON = 100L;

    public static class Ticket {
        public final String plateNumber;
        public final VehicleType vehicleType;
        public final ZoneType zoneType;
        public final Instant entryTime;

        public Ticket(String plateNumber, VehicleType vehicleType, ZoneType zoneType, Instant entryTime) {
            this.plateNumber = plateNumber;
            this.vehicleType = vehicleType;
            this.zoneType = zoneType;
            this.entryTime = entryTime;
        }
    }

    public static class Receipt {
        public final String plateNumber;
        public final VehicleType vehicleType;
        public final ZoneType zoneType;
        public final DiscountKind discountKind;
        public final long seconds;
        public final long fee;
        public final Instant exitTime;

        public Receipt(String plateNumber, VehicleType vehicleType, ZoneType zoneType,
                       DiscountKind discountKind, long seconds, long fee, Instant exitTime) {
            this.plateNumber = plateNumber;
            this.vehicleType = vehicleType;
            this.zoneType = zoneType;
            this.discountKind = discountKind;
            this.seconds = seconds;
            this.fee = fee;
            this.exitTime = exitTime;
        }
    }

    private final Map<String, Ticket> activeTickets = new ConcurrentHashMap<>();
    private final List<Receipt> history = new ArrayList<>();

    public synchronized Ticket checkIn(String plateNumber, VehicleType type) {
        String normalizedPlate = normalizePlate(plateNumber);
        if (type == null) {
            throw new IllegalArgumentException("차량 종류(type)는 비어 있을 수 없습니다.");
        }
        if (activeTickets.containsKey(normalizedPlate)) {
            throw new IllegalStateException("이미 입차 중인 차량입니다: " + normalizedPlate);
        }

        Vehicle vehicle = createVehicle(normalizedPlate, type);
        Ticket ticket = new Ticket(normalizedPlate, type, vehicle.targetZone(), Instant.now());
        activeTickets.put(normalizedPlate, ticket);
        return ticket;
    }

    public synchronized Receipt checkOut(String plateNumber, DiscountKind discountKind) {
        String normalizedPlate = normalizePlate(plateNumber);
        DiscountKind resolvedDiscount = (discountKind == null) ? DiscountKind.NONE : discountKind;

        Ticket ticket = activeTickets.remove(normalizedPlate);
        if (ticket == null) {
            throw new IllegalArgumentException("입차 기록이 없는 차량입니다: " + normalizedPlate);
        }

        Instant now = Instant.now();
        long elapsedSeconds = Math.max(1L, now.getEpochSecond() - ticket.entryTime.getEpochSecond());

        Vehicle vehicle = createVehicle(normalizedPlate, ticket.vehicleType);
        long baseFee = vehicle.calcFee(elapsedSeconds);
        long finalFee = applyDiscount(baseFee, resolvedDiscount);

        Receipt receipt = new Receipt(
                normalizedPlate, ticket.vehicleType, ticket.zoneType,
                resolvedDiscount, elapsedSeconds, finalFee, now
        );
        history.add(receipt);
        return receipt;
    }

    public synchronized Map<String, Integer> zoneSummary() {
        Map<String, Integer> counts = new HashMap<>();
        for (ZoneType zone : ZoneType.values()) {
            counts.put(zone.name(), 0);
        }
        for (Ticket ticket : activeTickets.values()) {
            counts.put(ticket.zoneType.name(), counts.get(ticket.zoneType.name()) + 1);
        }
        return counts;
    }

    public synchronized int activeCount() {
        return activeTickets.size();
    }

    public synchronized List<Ticket> getActiveTickets(String query) {
        String q = (query == null) ? "" : query.trim().toLowerCase();
        List<Ticket> list = new ArrayList<>();
        for (Ticket t : activeTickets.values()) {
            if (q.isEmpty() || t.plateNumber.toLowerCase().contains(q)) {
                list.add(t);
            }
        }
        list.sort(Comparator.comparing(t -> t.entryTime));
        return list;
    }

    public synchronized List<Receipt> getHistory() {
        return new ArrayList<>(history);
    }

    private long applyDiscount(long baseFee, DiscountKind discountKind) {
        if (baseFee <= 0L) {
            return 0L;
        }
        DiscountKind effective = (discountKind == null) ? DiscountKind.NONE : discountKind;

        return switch (effective) {
            case NONE -> baseFee;
            case PASS -> 0L;
            case EV -> {
                double maxDiscountRate = EV_DISCOUNT_RATE;
                long rawDiscount = (long) Math.floor(baseFee * maxDiscountRate);
                long truncatedDiscount = (rawDiscount / TRUNCATE_UNIT_WON) * TRUNCATE_UNIT_WON;
                yield Math.max(0L, baseFee - truncatedDiscount);
            }
        };
    }

    private Vehicle createVehicle(String plateNumber, VehicleType type) {
        if (type == null) {
            throw new IllegalArgumentException("지원하지 않는 차량 종류입니다: null");
        }
        return switch (type) {
            case CAR -> new PassengerCar(plateNumber);
            case TRUCK -> new HeavyTruck(plateNumber);
            case BUS -> new Bus(plateNumber);
            case EV -> new ElectricVehicle(plateNumber);
        };
    }

    private static String normalizePlate(String plateNumber) {
        if (plateNumber == null || plateNumber.isBlank()) {
            throw new IllegalArgumentException("차량 번호는 비어 있을 수 없습니다.");
        }
        return plateNumber.trim();
    }
}