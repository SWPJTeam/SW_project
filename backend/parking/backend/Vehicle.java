package parking.backend;

enum VehicleType {
    CAR, TRUCK, BUS, EV
}

enum ZoneType {
    GENERAL, LARGE, EV_CHARGING
}

enum DiscountKind {
    NONE, PASS, EV
}


public abstract class Vehicle {
    private static final long BASE_MINUTES = 30L;
    private static final long EXTRA_UNIT_MINUTES = 10L;

    private int weight;
    protected String plateNumber;
    protected VehicleType vehicleType;

    public Vehicle() {
        this.weight = 0;
    }

    public Vehicle(int w) {
        this.weight = w;
    }

    public Vehicle(String plateNumber, VehicleType vehicleType, int weight) {
        if (plateNumber == null || plateNumber.isBlank()) {
            throw new IllegalArgumentException("차량 번호는 비어 있을 수 없습니다.");
        }

        this.plateNumber = plateNumber;
        this.vehicleType = vehicleType;
        this.weight = weight;
    }

    public void goForward(int speed) {
        System.out.println("Going forward at the speed of " + speed + "km/h");
    }

    public int getWeight() {
        return weight;
    }

    public void setWeight(int updateWeight) {
        this.weight = updateWeight;
    }

    public String getPlateNumber() {
        return plateNumber;
    }

    public VehicleType getVehicleType() {
        return vehicleType;
    }

    protected long calculateWonjuFee(long seconds, long baseFee, long extraTenMinFee, long dailyMaxFee) {
        long safeSeconds = Math.max(0L, seconds);
        long totalMinutes = (safeSeconds + 59L) / 60L;

        long fee = baseFee;
        if (totalMinutes > BASE_MINUTES) {
            long extraMinutes = totalMinutes - BASE_MINUTES;
            long extraUnits = (extraMinutes + EXTRA_UNIT_MINUTES - 1L) / EXTRA_UNIT_MINUTES;
            fee += extraUnits * extraTenMinFee;
        }

        return Math.min(fee, dailyMaxFee);
    }

    public abstract ZoneType targetZone();
    public abstract long calcFee(long seconds);

    public static void main(String[] args) {
        Vehicle testVehicle = new PassengerCar("12가3456", 1000);
        testVehicle.goForward(50);
        System.out.println("Weight: " + testVehicle.getWeight());
        System.out.println("35분 요금: " + testVehicle.calcFee(35L * 60L));
    }
}

class PassengerCar extends Vehicle {
    private static final long BASE_FEE = 600L;
    private static final long EXTRA_TEN_MIN_FEE = 300L;
    private static final long DAILY_MAX_FEE = 6000L;

    PassengerCar(String plateNumber) {
        super(plateNumber, VehicleType.CAR, 1500);
    }

    PassengerCar(String plateNumber, int weight) {
        super(plateNumber, VehicleType.CAR, weight);
    }

    @Override
    public ZoneType targetZone() {
        return ZoneType.GENERAL;
    }

    @Override
    public long calcFee(long seconds) {
        return calculateWonjuFee(seconds, BASE_FEE, EXTRA_TEN_MIN_FEE, DAILY_MAX_FEE);
    }
}

class HeavyTruck extends Vehicle {
    private static final long BASE_FEE = 1200L;
    private static final long EXTRA_TEN_MIN_FEE = 600L;
    private static final long DAILY_MAX_FEE = 12000L;

    HeavyTruck(String plateNumber) {
        super(plateNumber, VehicleType.TRUCK, 5000);
    }

    @Override
    public ZoneType targetZone() {
        return ZoneType.LARGE;
    }

    @Override
    public long calcFee(long seconds) {
        return calculateWonjuFee(seconds, BASE_FEE, EXTRA_TEN_MIN_FEE, DAILY_MAX_FEE);
    }
}

class Bus extends Vehicle {
    private static final long BASE_FEE = 1200L;
    private static final long EXTRA_TEN_MIN_FEE = 600L;
    private static final long DAILY_MAX_FEE = 12000L;

    Bus(String plateNumber) {
        super(plateNumber, VehicleType.BUS, 7000);
    }

    @Override
    public ZoneType targetZone() {
        return ZoneType.LARGE;
    }

    @Override
    public long calcFee(long seconds) {
        return calculateWonjuFee(seconds, BASE_FEE, EXTRA_TEN_MIN_FEE, DAILY_MAX_FEE);
    }
}

class ElectricVehicle extends Vehicle {
    private static final long BASE_FEE = 600L;
    private static final long EXTRA_TEN_MIN_FEE = 300L;
    private static final long DAILY_MAX_FEE = 6000L;

    ElectricVehicle(String plateNumber) {
        super(plateNumber, VehicleType.EV, 1800);
    }

    @Override
    public ZoneType targetZone() {
        return ZoneType.EV_CHARGING;
    }

    @Override
    public long calcFee(long seconds) {
        return calculateWonjuFee(seconds, BASE_FEE, EXTRA_TEN_MIN_FEE, DAILY_MAX_FEE);
    }
}
