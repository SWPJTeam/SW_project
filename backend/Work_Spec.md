# 프로젝트 작업 명세서

## 1. 프로젝트 개요
- **프로젝트명**: 원주시 공영주차장 기준 주차 관리 시스템 백엔드
- **주차장 구성**: 1층 평면 구역(`GENERAL`, `LARGE`, `EV_CHARGING`) 기준 운영
- **개발 환경**: Java, Eclipse IDE, Git / GitHub
- **적용 기준**: 원주시 공영주차장 주차 요금 및 감면 기준
- **형상 관리**: Git/GitHub 커밋 히스토리를 통한 단계별 진행 내역 기록

## 2. 도메인 모델 및 핵심 구현
- **열거형(`enum`)**
  - `VehicleType`: `CAR`, `TRUCK`, `BUS`, `EV`
  - `ZoneType`: `GENERAL`, `LARGE`, `EV_CHARGING`
  - `DiscountKind`: `NONE`, `PASS`, `EV`
- **`Vehicle.java`**
  - `PassengerCar`, `HeavyTruck`, `Bus`, `ElectricVehicle` 구현 및 가상 1층 구역(`targetZone()`) 배정
  - 차량 번호 공백/null 검증 및 음수 주차 시간 방어 처리
  - 초 단위를 올림 분으로 환산 후 최초 30분 기본 요금 + 30분 초과분 10분 단위 올림 산정 및 1일 상한 적용
- **`ParkingStoreAndServer.java`**
  - `Ticket`(입차) 및 `Receipt`(출차 영수증) 모델 관리
  - `ConcurrentHashMap` 기반 현재 주차 차량 관리 및 출차 이력(`history`, `getHistory()`) 보관
  - 원주시 감면 원칙 반영(정기권 `PASS` 0원, 감면율 가장 높은 사유 1개 적용, 감면액 100원 미만 절사)
  - 빈 번호판, 중복 입차, 미입차 출차에 대한 예외 처리


## 4. 진행 단계
1. **1단계**: 원주시 기준 요금 계산식 및 중복 통합(`Vehicle.java`) 반영 및 GitHub 푸시
2. **2단계**: 할인 감면 원칙 및 예외 처리(`ParkingStoreAndServer.java`) 반영 및 GitHub 푸시
3. **3단계**: Java Swing 프론트엔드 연동 확인 및 시연 시나리오 점검
4. **4단계**: 전체 시나리오 테스트 및 최종 커밋 정리