# 주차장 관리 시스템

소프트웨어공학 2인 팀 프로젝트. 김원섭은 Java 데스크톱 프론트엔드를, 전승표는 차량·요금 규칙과 백엔드를 담당합니다.

[프로젝트 제안서](PROJECT_PROPOSAL.md) · [작업 명세서](SOFTWARE_REQUIREMENTS_SPECIFICATION.md) · [작업 명세서 이슈 #3](https://github.com/SWPJTeam/SW_project/issues/3)

## Windows 테스트용 실행 파일

[Windows test build](https://github.com/SWPJTeam/SW_project/actions/workflows/windows-test-build.yml)의 성공한 실행에서 **ParkingManager-windows-x64** 아티팩트를 다운로드합니다. 압축을 모두 푼 뒤 같은 폴더에서 `ParkingBackend.exe`를 먼저 실행하고 `ParkingManager.exe`를 엽니다. 테스트 중에는 서버 창을 열어 두세요. Java 런타임이 포함되어 별도로 Java를 설치할 필요가 없습니다.

테스트 빌드에서는 입·출차, 출차 영수증, 주차 차량 부분 번호 검색, 구역별 수용량 게이지를 확인할 수 있습니다. 아래의 작업 명세서 모드에서 사용하는 나머지 기능은 해당 API와 연결해야 합니다.

## 백엔드와 프론트엔드 실행

JDK 21, Maven 3.9 이상, 그래픽 데스크톱 환경이 필요합니다. 저장소 루트의 첫 번째 터미널에서 백엔드를 실행합니다.

```sh
javac -encoding UTF-8 -d backend/bin backend/parking/backend/*.java
java -cp backend/bin parking.backend.ParkingBackendMain
```

두 번째 터미널에서 프론트엔드를 실행합니다.

```sh
mvn -f frontend/pom.xml verify
mvn -f frontend/pom.xml compile exec:java
```

기본 서버 주소는 `http://localhost:8080`입니다. 주소는 환경 변수 `PARKING_API_URL` 또는 첫 번째 실행 인수로 설정하며 실행 인수가 우선합니다.

## 현재 백엔드에서 사용 가능한 기능

1. **일반 사용자**에서 차량 번호와 차종을 입력하고 **입차 등록**을 누릅니다. 배정 구역과 입차 시각을 확인할 수 있습니다.
2. **관리자 → 구역 현황 → 현황 조회**에서 구역별·전체 점유량을 `현재/최대 대수 · 사용률` 게이지로 확인합니다.
3. **일반 사용자**에서 같은 차량 번호로 **출차 정산**을 누릅니다. 화면에서 주차 시간과 서버가 반환한 최종 요금을 확인합니다.
4. **관리자 → 주차 차량**에서 번호 일부(예: `3456`)를 입력하고 **차량 검색**을 누르면 `12가3456`과 `34나3456` 등 일치하는 모든 입차 차량이 표시됩니다. 번호를 비워 검색하면 전체 입차 차량이 표시됩니다.
5. 출차 후 관리자 화면에서 다시 조회하면 차량 목록과 점유량에 반영됩니다.

서버 기본 수용량은 일반 20대, 화물차·버스 6대, 전기차 4대입니다. 서버 실행 전에 `PARKING_CAPACITY_GENERAL`, `PARKING_CAPACITY_LARGE`, `PARKING_CAPACITY_EV`로 각각 변경할 수 있습니다. 0인 구역은 미운영으로 표시되고, 최대 수용량에 도달한 구역은 입차 요청을 거절합니다.

현재 백엔드는 할인 적용 자격을 판단하는 API가 없어 프론트엔드는 기본 요금(`NONE`)으로 정산을 요청합니다. 면별 현황, 정기권 등록, 영수증 재조회, 이용 내역은 해당 백엔드 API가 필요합니다. 서버가 재시작되면 현재 프로토타입의 메모리 기록은 초기화됩니다.

### 작업 명세서 모드

작업 명세서의 HTTP API를 제공하는 서버가 준비되면 두 번째 인수에 `srs`를 전달해 정기권, 면별 상태, 이용 내역 등을 포함한 화면을 사용합니다.

```sh
mvn -f frontend/pom.xml compile exec:java -Dexec.args="http://localhost:8080 srs"
```

## 코드 구조와 API 설계

| 구성 | 책임과 설계 이유 |
| --- | --- |
| `ParkingApp` | Swing 화면과 결과 표시를 담당합니다. `SwingWorker`가 네트워크 요청을 처리해 화면이 멈추지 않도록 하고, 응답을 기다리는 동안 요청 버튼을 비활성화해 중복 클릭을 막습니다. |
| `Input` | 차량 번호 정규화와 날짜·검색 입력 검증을 담당합니다. 구역 점유, 정기권 중복, 요금 정책은 백엔드가 판단합니다. |
| `ParkingApi` | UI 동작을 HTTP 요청과 연결합니다. `enter`, `exit`, `receipt`, `registerPass`, `zones`, `active`, `history`가 화면 기능과 일대일로 대응합니다. |
| `PrototypeParkingApi` | 현재 백엔드의 쿼리 방식과 응답 구조를 처리합니다. 구역별 주차 대수와 정산 금액을 서버 값 그대로 표시합니다. |
| `ParkingData` | JSON 요청·응답 필드를 Java 레코드로 정의합니다. 차종 코드와 화면 표시명을 분리해 서버는 `EV`를 받고 화면에는 ‘전기차’가 표시됩니다. |

작업 명세서 모드에서 입차·출차·정기권 등록은 상태를 변경하므로 `POST`, 현황·영수증·검색 조회는 `GET`을 사용합니다. 출차 직후와 영수증 재조회에 동일한 `{session, receipt}` 구조를 사용해 같은 화면 표시 함수를 공유합니다. 서버가 반환한 정산액을 그대로 표시하므로 과거 영수증 금액이 프론트엔드의 규칙 변경으로 달라지지 않습니다.

현재 백엔드 모드는 입·출차를 `POST /api/checkin`, `POST /api/checkout`에 쿼리 파라미터로 전송합니다. `GET /api/vehicles?q=3456`은 차량 번호에 검색어가 포함되는 입차 기록과 검색 건수를 `{vehicles, count}` 형태로 돌려줍니다. `GET /api/zones`는 구역별 입차 대수와 `capacity`를 제공하며, 화면은 이 서버 값으로 구역별·전체 사용률을 계산합니다.

## 12월 4일 데모 변경 사항

| 항목 | 이전 데모 | 이번 데모 |
| --- | --- | --- |
| 백엔드 구조 | `ParkingStoreAndServer`가 서버와 데이터를 함께 관리 | `ParkingBackendMain`이 실행을 시작하고 `ParkingApiServer`와 `ParkingStore`가 요청 처리와 주차 데이터를 각각 담당 |
| 차량 검색 | `/api/active-vehicles?plateContains=…`의 배열 응답 | `/api/vehicles?q=…`의 목록과 건수 응답을 사용하며, 먼저 입차한 차량부터 표시 |
| 점유율 | 구역별 최대 수용량과 입차 대수로 표시 | 새 서버의 `/api/zones`에 최대 수용량을 복원해 게이지와 만차 제한을 이어서 사용 |
| Windows 빌드 검증 | 실행 파일 시작과 서버 상태 확인 | 시작에 더해 한글 번호 두 대 입차, 부분 검색, 구역 수용량, 출차 요금 및 점유 감소까지 확인 |

## 검증 및 데모

`mvn verify`는 입력 검증과 로컬 HTTP 테스트 서버를 사용한 프론트엔드 계약 테스트를 실행합니다. 데모는 전기차 `12가3456`과 일반 차량 `34나3456` 입차 → 관리자 화면에서 `3456` 검색으로 두 대 확인 → 전기차 구역 `1/4대 · 25%` 확인 → 전기차 출차와 영수증 확인 → 검색 결과 한 대 및 전기차 구역 `0/4대 · 0%` 확인 순서로 진행할 수 있습니다.
