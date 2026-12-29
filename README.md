# Calender

Windows와 Android에서 함께 쓰는 캘린더 앱입니다. 현재 설계와 병합 규칙이 정해졌고 앱은 아직 없습니다.

- [SPEC.md](SPEC.md): 전체 명세
- [shared/schema.md](shared/schema.md): 데이터 형식과 병합 규칙
- `shared/test-vectors/`: 두 앱이 함께 통과해야 하는 테스트 데이터

규칙 테스트 실행: `python3 shared/reference/run_tests.py`

일정 데이터는 이 저장소가 아니라 별도의 비공개 저장소에 저장합니다. 토큰이나 서명 키를 이 저장소에 올리지 마세요.
