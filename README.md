# Calender

Windows와 Android에서 함께 쓰는 캘린더와 리마인더 앱입니다. Android 앱은 시험판이 동작하고, Windows 앱은 첫 시험판을 확인하는 중입니다.

- [SPEC.md](SPEC.md): 전체 명세
- [shared/schema.md](shared/schema.md): 데이터 형식과 병합 규칙
- [DESIGN.md](DESIGN.md): 디자인 기준
- `shared/test-vectors/`: 두 앱이 함께 통과해야 하는 테스트 데이터

규칙 테스트 실행: `python3 shared/reference/run_tests.py`

일정 데이터는 이 저장소가 아니라 별도의 비공개 저장소에 저장합니다. 토큰이나 서명 키를 이 저장소에 올리지 마세요.
