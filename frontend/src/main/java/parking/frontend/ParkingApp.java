package parking.frontend;

import com.formdev.flatlaf.FlatDarkLaf;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import static parking.frontend.ParkingData.*;

public final class ParkingApp {
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    private static final Color BACKGROUND = new Color(25, 30, 43);
    private static final Color INK = new Color(232, 237, 246);
    private static final Color ACCENT = new Color(159, 170, 255);
    private static final Color NAVY = new Color(31, 37, 53);
    private static final Color SURFACE = new Color(39, 46, 65);
    private static final Color ERROR = new Color(255, 170, 180);

    private final ParkingApi api;
    private final JLabel status = new JLabel("메뉴에서 작업을 선택하세요.");
    private final List<AbstractButton> buttons = new ArrayList<>();

    private ParkingApp(ParkingApi api) {
        this.api = api;
    }

    public static void main(String[] args) {
        String configuredUrl = System.getenv("PARKING_API_URL");
        String url = args.length > 0 ? args[0]
                : configuredUrl == null || configuredUrl.isBlank() ? "http://localhost:8080" : configuredUrl;
        ParkingApi api = new ParkingApi(URI.create(url));
        String mode = args.length > 1 ? args[1] : "prototype";
        if (!List.of("prototype", "srs").contains(mode) || args.length > 2) {
            throw new IllegalArgumentException("실행 인수는 서버 주소와 prototype 또는 srs 모드입니다.");
        }
        SwingUtilities.invokeLater(() -> {
            FlatDarkLaf.setup();
            UIManager.put("Component.arc", 10);
            UIManager.put("Button.arc", 10);
            UIManager.put("TextComponent.arc", 10);
            UIManager.put("Component.focusColor", ACCENT);
            new ParkingApp(api).show(url, mode.equals("prototype"));
        });
    }

    private void show(String url, boolean prototype) {
        JFrame frame = new JFrame("주차장 관리 시스템");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(BACKGROUND);
        root.setBorder(new EmptyBorder(18, 20, 18, 20));

        JPanel header = new JPanel(new GridLayout(0, 1, 0, 5));
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(14, 18, 14, 18));
        JLabel title = new JLabel("주차장 관리 시스템");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24));
        title.setForeground(Color.WHITE);
        header.add(title);
        JLabel connection = new JLabel("API 서버  " + url + (prototype ? "  ·  현재 백엔드" : "  ·  작업 명세서 API"));
        connection.setForeground(new Color(207, 224, 235));
        header.add(connection);

        JTabbedPane menus = new JTabbedPane(JTabbedPane.LEFT);
        menus.putClientProperty("JTabbedPane.minimumTabWidth", 118);
        menus.putClientProperty("JTabbedPane.tabHeight", 46);
        if (prototype) {
            PrototypeParkingApi connected = new PrototypeParkingApi(api);
            menus.addTab("일반 사용자", prototypeUser(connected));
            menus.addTab("관리자", prototypeAdmin(connected));
        } else {
            menus.addTab("일반 사용자", userTabs());
            menus.addTab("관리자", adminTabs());
        }

        status.setForeground(INK);
        status.setOpaque(true);
        status.setBackground(SURFACE);
        status.setBorder(new EmptyBorder(9, 12, 9, 12));
        status.putClientProperty("html.disable", true);
        root.add(header, BorderLayout.NORTH);
        root.add(menus, BorderLayout.CENTER);
        root.add(status, BorderLayout.SOUTH);
        frame.setContentPane(root);
        frame.setMinimumSize(new Dimension(1040, 560));
        frame.setSize(1100, 660);
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
    }

    private JPanel prototypeUser(PrototypeParkingApi connected) {
        JTextField entryPlate = new JTextField(13);
        JComboBox<VehicleType> vehicleType = new JComboBox<>(VehicleType.values());
        JTextField exitPlate = new JTextField(13);
        JTextArea result = output();
        JButton entry = button("입차 등록", () -> {
            String plate = Input.plate(entryPlate.getText(), false);
            VehicleType type = (VehicleType) vehicleType.getSelectedItem();
            run(() -> connected.enter(plate, type), ticket -> {
                showText(result, """
                        입차 등록 완료

                        차량 번호   %s
                        차종        %s
                        배정 구역   %s
                        입차 시각   %s (KST)
                        """.formatted(PrototypeParkingApi.displayText(ticket.plate()),
                        ticket.type(), ticket.zone(), time(ticket.entryTime())));
            }, "입차를 등록했습니다.");
        });
        JButton exit = button("출차 차량 찾기", () -> findCheckoutVehicle(exitPlate, query ->
                connected.activeVehicles(query).stream()
                        .map(ticket -> new CheckoutCandidate(PrototypeParkingApi.displayText(ticket.plate()),
                                ticket.type(), ticket.zone().toString()))
                        .toList(), plate -> run(() -> connected.exit(plate),
                        receipt -> showText(result, """
                                주차 영수증

                                차량 번호   %s
                                차종        %s
                                주차 구역   %s
                                주차 시간   %d분 %d초
                                최종 요금   %s
                                """.formatted(PrototypeParkingApi.displayText(receipt.plate()), receipt.type(),
                                receipt.zone(), receipt.seconds() / 60, receipt.seconds() % 60, won(receipt.fee()))),
                        "출차를 정산했습니다.")));
        JPanel forms = new JPanel(new GridLayout(1, 2, 14, 0));
        forms.add(vehicleForm("입차", "차량 번호", entryPlate, row(label("차종", vehicleType), vehicleType), entry));
        forms.add(vehicleForm("출차", "차량 번호 일부", exitPlate, new JLabel("번호의 일부를 입력한 뒤 차량을 선택하세요."), exit));
        showText(result, "차량 번호를 입력하면 이곳에 입차 확인이나 출차 영수증이 표시됩니다.");
        return panel(forms, new JScrollPane(result));
    }

    private static JPanel vehicleForm(String heading, String fieldLabel, JTextField plate, JComponent details, JButton submit) {
        JPanel card = card();
        JLabel title = new JLabel(heading);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 19f));
        card.add(title);
        card.add(row(label(fieldLabel, plate), plate));
        card.add(details);
        card.add(row(submit));
        plate.addActionListener(event -> submit.doClick());
        return card;
    }

    private void findCheckoutVehicle(JTextField input, CheckoutSearch search, Consumer<String> settle) {
        String query = Input.plate(input.getText(), false);
        run(() -> search.find(query), candidates -> {
            if (candidates.isEmpty()) {
                message("출차할 수 있는 일치 차량이 없습니다.", false);
                return;
            }

            JList<CheckoutCandidate> list = new JList<>(candidates.toArray(CheckoutCandidate[]::new));
            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            list.setVisibleRowCount(Math.min(8, candidates.size()));
            list.getAccessibleContext().setAccessibleName("출차할 차량 선택");
            JButton confirm = new JButton("선택 차량 정산");
            JButton cancel = new JButton("취소");
            confirm.setEnabled(false);
            list.addListSelectionListener(event -> confirm.setEnabled(!list.isSelectionEmpty()));

            JOptionPane pane = new JOptionPane(new JScrollPane(list), JOptionPane.PLAIN_MESSAGE,
                    JOptionPane.DEFAULT_OPTION, null, new Object[]{confirm, cancel}, cancel);
            JDialog dialog = pane.createDialog(input, "출차할 차량 선택");
            confirm.addActionListener(event -> {
                pane.setValue(confirm);
                dialog.dispose();
            });
            cancel.addActionListener(event -> dialog.dispose());
            dialog.getRootPane().setDefaultButton(confirm);
            dialog.setVisible(true);
            dialog.dispose();

            if (pane.getValue() == confirm) {
                String plate = list.getSelectedValue().plate();
                SwingUtilities.invokeLater(() -> settle.accept(plate));
            } else {
                message("출차 차량 선택을 취소했습니다.", false);
            }
        }, "출차할 차량을 선택하세요.");
    }

    @FunctionalInterface
    private interface CheckoutSearch {
        List<CheckoutCandidate> find(String query) throws IOException, InterruptedException;
    }

    private record CheckoutCandidate(String plate, VehicleType type, String location) {
        @Override
        public String toString() {
            return plate + "   ·   " + type + "   ·   " + location;
        }
    }

    private JTabbedPane prototypeAdmin(PrototypeParkingApi connected) {
        JTabbedPane tabs = new JTabbedPane();
        OccupancyGauge general = new OccupancyGauge(ZoneType.GENERAL);
        OccupancyGauge large = new OccupancyGauge(ZoneType.LARGE);
        OccupancyGauge ev = new OccupancyGauge(ZoneType.EV_CHARGING);
        OccupancyGauge total = new OccupancyGauge(null);
        JPanel counts = new JPanel(new GridLayout(1, 4, 12, 0));
        counts.setOpaque(false);
        Grid zoneVehicles = new Grid("차량 번호", "차종", "구역", "입차 시각 (KST)");
        JLabel zoneHeading = new JLabel("구역 카드를 누르면 주차 차량이 표시됩니다.");
        JPanel result = new JPanel(new BorderLayout(0, 12));
        result.setOpaque(false);
        JPanel details = new JPanel(new BorderLayout(0, 8));
        details.setOpaque(false);
        details.add(zoneHeading, BorderLayout.NORTH);
        details.add(zoneVehicles.scroll, BorderLayout.CENTER);
        result.add(counts, BorderLayout.NORTH);
        result.add(details, BorderLayout.CENTER);

        Consumer<OccupancyGauge> select = gauge -> run(() -> connected.activeVehicles(""), tickets -> {
            zoneVehicles.clear();
            int count = 0;
            for (var ticket : tickets) {
                if (gauge.zoneType == null || ticket.zone() == gauge.zoneType) {
                    zoneVehicles.add(PrototypeParkingApi.displayText(ticket.plate()), ticket.type(),
                            ticket.zone(), time(ticket.entryTime()));
                    count++;
                }
            }
            zoneHeading.setText(gauge.title + " · " + (count == 0 ? "주차 차량 없음" : count + "대"));
        }, "선택한 구역의 차량을 조회했습니다.");
        for (OccupancyGauge gauge : List.of(general, large, ev, total)) {
            counts.add(gaugeButton(gauge, () -> select.accept(gauge)));
        }
        JButton refresh = button("현황 조회", () -> run(connected::zones, summary -> {
            var capacity = summary.capacity();
            general.update(summary.general(), capacity == null ? null : capacity.general());
            large.update(summary.large(), capacity == null ? null : capacity.large());
            ev.update(summary.evCharging(), capacity == null ? null : capacity.evCharging());
            total.update(summary.activeCount(), capacity == null ? null : capacity.total());
            zoneVehicles.clear();
            zoneHeading.setText("구역 카드를 누르면 주차 차량이 표시됩니다.");
        }, "구역별 주차 대수를 조회했습니다."));
        tabs.addTab("구역 현황", panel(row(refresh), result));

        Grid vehicles = new Grid("차량 번호", "차종", "구역", "입차 시각 (KST)");
        JTextField partial = new JTextField(14);
        JButton search = button("차량 검색", () -> {
            String plate = Input.plate(partial.getText(), true);
            vehicles.clear();
            run(() -> connected.activeVehicles(plate), tickets -> {
                for (var ticket : tickets) {
                    vehicles.add(PrototypeParkingApi.displayText(ticket.plate()), ticket.type(),
                            ticket.zone(), time(ticket.entryTime()));
                }
                message(tickets.isEmpty() ? "조건에 맞는 주차 차량이 없습니다."
                        : "주차 차량 " + tickets.size() + "대를 찾았습니다.", false);
            }, "주차 차량을 조회했습니다.");
        });
        partial.addActionListener(event -> search.doClick());
        tabs.addTab("주차 차량", panel(row(label("차량 번호 일부", partial), partial, search), vehicles.scroll));
        return tabs;
    }

    private static JPanel card() {
        JPanel card = new JPanel(new GridLayout(0, 1, 0, 4));
        card.setBackground(SURFACE);
        card.setBorder(new EmptyBorder(12, 16, 12, 16));
        return card;
    }

    private JButton gaugeButton(OccupancyGauge gauge, Runnable action) {
        JButton button = button("", action);
        button.getAccessibleContext().setAccessibleName(gauge.title + " 차량 목록");
        button.setBackground(SURFACE);
        button.setLayout(new BorderLayout());
        button.setBorder(BorderFactory.createEmptyBorder());
        gauge.card.setOpaque(false);
        button.add(gauge.card, BorderLayout.CENTER);
        return button;
    }

    private static final class OccupancyGauge {
        private final ZoneType zoneType;
        private final String title;
        private final JPanel card = card();
        private final JProgressBar bar = new JProgressBar(0, 100);

        OccupancyGauge(ZoneType zoneType) {
            this.zoneType = zoneType;
            title = zoneType == null ? "전체 주차 중" : zoneType.toString();
            card.add(new JLabel(title));
            bar.setStringPainted(true);
            bar.setForeground(ACCENT);
            bar.setString("미조회");
            bar.getAccessibleContext().setAccessibleName(title + " 주차 사용률");
            card.add(bar);
        }

        void update(int occupied, Integer capacity) {
            if (capacity == null) {
                bar.setValue(0);
                bar.setString(occupied + "대 · 정원 미제공");
            } else if (capacity == 0) {
                bar.setValue(0);
                bar.setString(occupied + "/0대 · 미운영");
            } else {
                long percent = (long) occupied * 100 / capacity;
                bar.setValue((int) Math.min(percent, 100));
                bar.setString(occupied + "/" + capacity + "대 · " + percent + "%");
            }
        }
    }

    private JTabbedPane userTabs() {
        JTabbedPane tabs = new JTabbedPane();
        JTextField entryPlate = new JTextField(13);
        JComboBox<VehicleType> vehicleType = new JComboBox<>(VehicleType.values());
        JTextField exitPlate = new JTextField(13);
        JTextField receiptId = new JTextField(30);
        LocalDate today = LocalDate.now(KOREA);
        JTextField passPlate = new JTextField(13);
        JTextField passFrom = new JTextField(today.toString(), 10);
        JTextField passThrough = new JTextField(today.plusMonths(1).toString(), 10);

        JTextArea parkingResult = output();
        JButton entry = button("입차 등록", () -> {
            String plate = Input.plate(entryPlate.getText(), false);
            VehicleType type = (VehicleType) vehicleType.getSelectedItem();
            run(() -> api.enter(plate, type), session -> {
                receiptId.setText(session.sessionId());
                showText(parkingResult, """
                        입차 등록 완료

                        차량 번호   %s
                        차종          %s
                        배정 주차 면  %s
                        입차 시각    %s
                        기록 ID      %s
                        """.formatted(session.plateNumber(), session.vehicleType(), session.spotId(),
                        time(session.enteredAt()), session.sessionId()));
            }, "입차를 등록했습니다.");
        });
        JButton exit = button("출차 차량 찾기", () -> findCheckoutVehicle(exitPlate, query ->
                api.active(query, null).stream()
                        .map(session -> new CheckoutCandidate(session.plateNumber(), session.vehicleType(),
                                session.spotId()))
                        .toList(), plate -> run(() -> api.exit(plate), settlement -> {
                    receiptId.setText(settlement.session().sessionId());
                    showText(parkingResult, receiptText(settlement));
                }, "출차를 정산했습니다.")));
        exitPlate.addActionListener(event -> exit.doClick());
        JPanel parkingForms = new JPanel(new GridLayout(0, 1));
        parkingForms.add(row(label("입차 차량 번호", entryPlate), entryPlate,
                label("차종", vehicleType), vehicleType, entry));
        parkingForms.add(row(label("출차 차량 번호 일부", exitPlate), exitPlate, exit));
        tabs.addTab("입·출차", panel(parkingForms, new JScrollPane(parkingResult)));

        JTextArea receiptResult = output();
        JButton receipt = button("영수증 조회", () -> {
            String id = receiptId.getText().trim();
            if (!id.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) {
                throw new IllegalArgumentException("주차 기록 ID를 UUID 형식으로 입력하세요.");
            }
            run(() -> api.receipt(UUID.fromString(id).toString()),
                    result -> showText(receiptResult, receiptText(result)), "영수증을 조회했습니다.");
        });
        tabs.addTab("영수증", panel(row(label("주차 기록 ID", receiptId), receiptId, receipt),
                new JScrollPane(receiptResult)));

        JTextArea passResult = output();
        JButton pass = button("정기권 등록", () -> {
            String plate = Input.plate(passPlate.getText(), false);
            LocalDate from = Input.date(passFrom.getText());
            LocalDate through = Input.date(passThrough.getText());
            Input.checkRange(from, through);
            run(() -> api.registerPass(plate, from, through), result -> showText(passResult, """
                    정기권 등록 완료

                    차량 번호  %s
                    유효 기간  %s ~ %s (양끝 포함)
                    정기권 ID  %s
                    """.formatted(result.plateNumber(), result.validFrom(), result.validThrough(),
                    result.passId())), "정기권을 등록했습니다.");
        });
        tabs.addTab("정기권", panel(row(label("차량 번호", passPlate), passPlate,
                label("시작일", passFrom), passFrom, label("종료일", passThrough), passThrough, pass),
                new JScrollPane(passResult)));
        return tabs;
    }

    private JTabbedPane adminTabs() {
        JTabbedPane tabs = new JTabbedPane();
        Grid zones = new Grid("구역", "전체", "사용 중", "빈 면");
        JPanel parkingMap = new JPanel();
        parkingMap.setLayout(new BoxLayout(parkingMap, BoxLayout.Y_AXIS));
        JPanel gauges = new JPanel(new GridLayout(1, 0, 12, 0));
        gauges.setOpaque(false);
        JPanel zoneSummary = new JPanel(new BorderLayout(0, 8));
        zoneSummary.setOpaque(false);
        zoneSummary.add(gauges, BorderLayout.NORTH);
        zoneSummary.add(zones.scroll, BorderLayout.CENTER);
        Grid zoneVehicles = new Grid("차량 번호", "차종", "주차 면", "입차 시각 (KST)");
        JLabel zoneHeading = new JLabel("구역 카드를 누르면 주차 차량이 표시됩니다.");
        JPanel vehicleDetail = new JPanel(new BorderLayout(0, 8));
        vehicleDetail.add(zoneHeading, BorderLayout.NORTH);
        vehicleDetail.add(zoneVehicles.scroll, BorderLayout.CENTER);
        JTabbedPane zoneDetail = new JTabbedPane();
        zoneDetail.addTab("면별 상태", new JScrollPane(parkingMap));
        zoneDetail.addTab("구역 차량", vehicleDetail);
        JButton refresh = button("현황 조회", () -> run(api::zones, result -> {
            zones.clear();
            for (java.awt.Component component : gauges.getComponents()) {
                buttons.remove(component);
            }
            gauges.removeAll();
            parkingMap.removeAll();
            zoneVehicles.clear();
            zoneHeading.setText("구역 카드를 누르면 주차 차량이 표시됩니다.");
            if (!result.isEmpty()) {
                OccupancyGauge overall = new OccupancyGauge(null);
                overall.update(result.stream().mapToInt(Zone::occupied).sum(),
                        result.stream().mapToInt(Zone::capacity).sum());
                gauges.add(gaugeButton(overall, () ->
                        loadZoneSessions(overall, null, zoneVehicles, zoneHeading, zoneDetail)));
            }
            for (Zone zone : result) {
                zones.add(zone.zoneType(), zone.capacity(), zone.occupied(), zone.available());
                OccupancyGauge gauge = new OccupancyGauge(zone.zoneType());
                gauge.update(zone.occupied(), zone.capacity());
                Set<String> spotIds = zone.spots().stream().map(Spot::spotId).collect(Collectors.toSet());
                gauges.add(gaugeButton(gauge, () ->
                        loadZoneSessions(gauge, spotIds, zoneVehicles, zoneHeading, zoneDetail)));
                parkingMap.add(zoneTiles(zone));
            }
            gauges.revalidate();
            gauges.repaint();
            parkingMap.revalidate();
            parkingMap.repaint();
            if (result.isEmpty()) {
                message("등록된 구역이 없습니다.", false);
            }
        }, "구역 현황을 갱신했습니다."));
        tabs.addTab("구역 현황", panel(row(refresh), split(zoneSummary, zoneDetail)));

        Grid active = new Grid("차량 번호", "차종", "주차 면", "입차 시각 (KST)", "기록 ID");
        JTextField partial = new JTextField(11);
        JTextField minimum = new JTextField(6);
        JButton search = button("차량 검색", () -> {
            String plate = Input.plate(partial.getText(), true);
            Integer minutes = Input.minutes(minimum.getText());
            run(() -> api.active(plate, minutes), sessions -> {
                active.clear();
                for (Session s : sessions) {
                    active.add(s.plateNumber(), s.vehicleType(), s.spotId(), time(s.enteredAt()), s.sessionId());
                }
                if (sessions.isEmpty()) {
                    message("조건에 맞는 주차 차량이 없습니다.", false);
                }
            }, "주차 차량을 조회했습니다.");
        });
        partial.addActionListener(event -> search.doClick());
        tabs.addTab("주차 차량", panel(row(label("차량 번호 일부", partial), partial,
                label("최소 주차 시간(분)", minimum), minimum, search), active.scroll));

        Grid history = new Grid("차량 번호", "차종", "주차 면", "입차 시각 (KST)",
                "출차 시각 (KST)", "기록 ID");
        Grid totals = new Grid("출차일 (KST)", "출차 건수", "최종 요금 합계");
        JTextField historyPlate = new JTextField(10);
        LocalDate today = LocalDate.now(KOREA);
        JTextField fromField = new JTextField(today.minusDays(6).toString(), 10);
        JTextField toField = new JTextField(today.toString(), 10);
        JButton load = button("이용 내역 조회", () -> {
            LocalDate from = Input.date(fromField.getText());
            LocalDate to = Input.date(toField.getText());
            Input.checkRange(from, to);
            String plate = Input.plate(historyPlate.getText(), true);
            run(() -> api.history(from, to, plate), result -> {
                history.clear();
                totals.clear();
                for (Session s : result.sessions()) {
                    history.add(s.plateNumber(), s.vehicleType(), s.spotId(), time(s.enteredAt()),
                            time(s.exitedAt()), s.sessionId());
                }
                for (DailyTotal total : result.dailyTotals()) {
                    totals.add(total.date(), total.exitCount(), won(total.totalFeeWon()));
                }
                if (result.sessions().isEmpty()) {
                    message("조건에 맞는 출차 기록이 없습니다.", false);
                }
            }, "이용 내역과 일별 집계를 조회했습니다.");
        });
        tabs.addTab("이용 내역", panel(row(label("시작일", fromField), fromField,
                label("종료일", toField), toField, label("차량 번호", historyPlate), historyPlate, load),
                split(history.scroll, totals.scroll)));
        return tabs;
    }

    private void loadZoneSessions(OccupancyGauge gauge, Set<String> spotIds, Grid vehicles,
                                  JLabel heading, JTabbedPane details) {
        run(() -> api.active("", null), sessions -> {
            vehicles.clear();
            int count = 0;
            for (Session session : sessions) {
                if (spotIds == null || spotIds.contains(session.spotId())) {
                    vehicles.add(session.plateNumber(), session.vehicleType(), session.spotId(),
                            time(session.enteredAt()));
                    count++;
                }
            }
            heading.setText(gauge.title + " · " + (count == 0 ? "주차 차량 없음" : count + "대"));
            details.setSelectedIndex(1);
        }, "선택한 구역의 차량을 조회했습니다.");
    }

    private JButton button(String name, Runnable action) {
        JButton button = new JButton(name);
        button.setBackground(ACCENT);
        button.setForeground(NAVY);
        button.addActionListener(event -> {
            try {
                action.run();
            } catch (IllegalArgumentException e) {
                message(e.getMessage(), true);
            }
        });
        buttons.add(button);
        return button;
    }

    private <T> void run(Callable<T> request, Consumer<T> render, String success) {
        buttons.forEach(button -> button.setEnabled(false));
        message("서버 응답을 기다리는 중입니다.", false);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return request.call();
            }

            @Override
            protected void done() {
                try {
                    T result = get();
                    message(success, false);
                    render.accept(result);
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof ParkingApi.ApiException) {
                        message(cause.getMessage(), true);
                    } else if (cause instanceof IOException) {
                        message("서버와 통신하지 못했습니다. 연결을 확인하고, 등록·정산은 재시도 전에 결과를 조회하세요.", true);
                    } else {
                        message("요청을 처리하는 중 오류가 발생했습니다.", true);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    message("요청이 중단되었습니다.", true);
                } catch (RuntimeException e) {
                    message("서버 응답을 표시할 수 없습니다. API 응답 형식을 확인하세요.", true);
                } finally {
                    buttons.forEach(button -> button.setEnabled(true));
                }
            }
        }.execute();
    }

    private void message(String text, boolean error) {
        status.setForeground(error ? ERROR : INK);
        status.setBackground(error ? new Color(73, 37, 52) : SURFACE);
        status.setText(text);
    }

    private static JPanel row(JComponent... components) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        panel.setOpaque(false);
        for (JComponent component : components) {
            panel.add(component);
        }
        return panel;
    }

    private static JLabel label(String text, JComponent input) {
        JLabel label = new JLabel(text);
        label.setLabelFor(input);
        return label;
    }

    private static JPanel panel(JComponent form, JComponent results) {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBackground(BACKGROUND);
        panel.setBorder(new EmptyBorder(10, 12, 12, 12));
        panel.add(form, BorderLayout.NORTH);
        panel.add(results, BorderLayout.CENTER);
        return panel;
    }

    private static JTextArea output() {
        JTextArea output = new JTextArea();
        output.setEditable(false);
        output.setFont(new JLabel().getFont().deriveFont(15f));
        output.setBorder(new EmptyBorder(14, 16, 14, 16));
        return output;
    }

    private static void showText(JTextArea area, String text) {
        area.setText(text);
        area.setCaretPosition(0);
    }

    private static JPanel zoneTiles(Zone zone) {
        JPanel group = new JPanel(new BorderLayout(0, 8));
        group.setBorder(new EmptyBorder(10, 12, 10, 12));
        group.add(new JLabel(zone.zoneType().toString()), BorderLayout.NORTH);
        JPanel tiles = new JPanel(new GridLayout(0, 5, 8, 8));
        for (Spot spot : zone.spots()) {
            JLabel tile = new JLabel(spot.spotId() + (spot.occupied() ? " · 사용 중" : " · 빈 면"),
                    SwingConstants.CENTER);
            tile.setBorder(new EmptyBorder(8, 5, 8, 5));
            tile.setOpaque(true);
            tile.setForeground(spot.occupied() ? INK : new Color(167, 240, 214));
            tile.setBackground(spot.occupied() ? SURFACE : new Color(25, 65, 58));
            tiles.add(tile);
        }
        group.add(tiles, BorderLayout.CENTER);
        group.setMaximumSize(new Dimension(Integer.MAX_VALUE, group.getPreferredSize().height));
        return group;
    }

    private static JSplitPane split(JComponent top, JComponent bottom) {
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, bottom);
        split.setResizeWeight(0.6);
        return split;
    }

    private static String time(String timestamp) {
        return OffsetDateTime.parse(timestamp).atZoneSameInstant(KOREA).format(DISPLAY_TIME);
    }

    private static String won(long value) {
        return String.format(Locale.KOREA, "%,d원", value);
    }

    private static String receiptText(Settlement settlement) {
        Session s = settlement.session();
        Receipt r = settlement.receipt();
        String discount = switch (r.discountKind()) {
            case "NONE" -> "없음";
            case "PASS" -> "정기권";
            case "EV" -> "전기차";
            default -> r.discountKind();
        };
        return """
                주차 영수증

                차량 번호    %s
                배정 주차 면  %s
                입차 시각    %s (KST)
                출차 시각    %s (KST)
                총 주차 시간  %d분
                할인 전 요금  %s
                할인 금액    %s (%s)
                최종 요금    %s
                기록 ID      %s
                """.formatted(s.plateNumber(), s.spotId(), time(s.enteredAt()), time(s.exitedAt()),
                r.durationMinutes(), won(r.grossFeeWon()), won(r.discountWon()), discount,
                won(r.totalFeeWon()), s.sessionId());
    }

    private static final class Grid {
        private final DefaultTableModel model;
        private final JScrollPane scroll;

        Grid(String... columns) {
            model = new DefaultTableModel(columns, 0) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };
            JTable table = new JTable(model);
            table.setFillsViewportHeight(true);
            table.setRowHeight(24);
            scroll = new JScrollPane(table);
        }

        void clear() {
            model.setRowCount(0);
        }

        void add(Object... values) {
            model.addRow(values);
        }
    }
}
