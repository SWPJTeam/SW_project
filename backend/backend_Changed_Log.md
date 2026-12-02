# 백엔드 변경 이력

## 2026-12-02 — 원주 감면 원칙 및 입·출차 예외 처리 보완 (진행 중)
- **대상 파일**: `backend/parking/backend/ParkingStoreAndServer.java`, `backend/CHANGE_LOG.md`
- **변경 내용**:
  - 정기권(`PASS`) 0원 처리 및 전기차 감면(`EV`) 등 최고 감면율 1개 적용·100원 미만 절사(`applyDiscount`) 반영
  - 차량 번호 공백/null 검증(`normalizePlate`), 중복 입차(`IllegalStateException`), 미입차 출차(`IllegalArgumentException`) 예외 처리 강화
  - 쿼리 파라미터 디코딩(`URLDecoder`) 및 잘못된 입력 시 `400` JSON 에러 응답 정리

## 2026-12-02 — 작업 명세서(`backend/Work_Spec.md`) 커밋 및 푸시 (`eae3e04`)
- **대상 파일**: `backend/Work_Spec.md`, `backend/parking/backend/Vehicle.java`
- **변경 내용**:
  - 가상 1층 평면 구역(`GENERAL`, `LARGE`, `EV_CHARGING`) 기준 작업 명세서 `backend/Work_Spec.md` 추가 및 원격 반영
  - `PassengerCar.calcFee` 닫는 중괄호(`}`) 누락 수정 및 `HeavyTruck`, `Bus`, `ElectricVehicle` 클래스 구조 정리

## 2026-11-29 — 원주 기준 요금 계산식 및 공통 계산 메서드 통합
- **대상 파일**: `backend/parking/backend/Vehicle.java`
- **변경 내용**:
  - 초 단위를 올림 분으로 환산한 뒤 최초 30분 기본 요금 + 30분 초과분 10분 단위 올림 및 1일 상한을 적용하는 `calculateWonjuFee` 추가
  - `PassengerCar`, `HeavyTruck`, `Bus`, `ElectricVehicle` 요금 계산식을 `calculateWonjuFee`로 통합하고 빈 번호판 검증 추가