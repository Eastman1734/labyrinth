# Labyrinth

[English](README.md) | [Русский](README.ru.md) | **한국어**

Wear OS용 기울기 조작 볼 미로 게임으로, 갤럭시 워치 울트라(Galaxy Watch Ultra)를 위해 만들었습니다.
손목을 기울여 공을 둥근 미로의 중앙에 있는 구멍까지 굴려 보내세요.

<table>
<tr>
<td align="center"><img src="docs/images/screens/01-splash.png" width="260" alt="시작 화면"><br>시작 화면</td>
<td align="center"><img src="docs/images/screens/02-easy-blue.png" width="260" alt="쉬운 레벨"><br>쉬운 레벨 (차가운 파란색)</td>
<td align="center"><img src="docs/images/screens/03-mid-green.png" width="260" alt="중간 레벨"><br>중간 레벨 (초록색)</td>
</tr>
<tr>
<td align="center"><img src="docs/images/screens/04-parallax.png" width="260" alt="벽 시차 효과"><br>시계를 기울이면 벽도 함께 기울어집니다</td>
<td align="center"><img src="docs/images/screens/05-hard-red.png" width="260" alt="어려운 레벨"><br>어려운 레벨 (빨간색)</td>
<td align="center"><img src="docs/images/screens/06-neutral-tilt.png" width="260" alt="중립 기울기 설정"><br>길게 누르면 현재 기울기가 기준이 됩니다</td>
</tr>
</table>

## 이 게임에 대하여

Labyrinth는 소련의 볼 미로 퍼즐에서 영감을 받았습니다. 동심원 모양의 벽으로 이루어진
둥근 휴대용 장난감을 손에 들고 기울여서, 작은 공을 중앙까지 보내는 퍼즐입니다.

목표는 이 오래된 퍼즐을 손목시계에서도 정말 재미있게 만드는 것이었고, 이는 쉬운 일이
아닙니다. 화면은 아주 작고, 손에 쥘 장난감도 없으며, 그저 미끄러지는 점은 아무 느낌도
주지 못합니다. 그래서 공은 실제 공처럼 움직입니다. 구르면서 속도가 붙고, 저절로
느려지며, 벽에 튕깁니다. 미로는 통로가 언제나 공이 지나갈 만큼 넓고, 모든 레벨에
중앙으로 가는 길이 하나뿐이 되도록 만들었습니다.

테스트에 참여한 분들의 반응도 좋았습니다.

## 게임 소개

- **30개 레벨**: 여섯 단계, 고리 5~10개. 한 단계 안에서는 레벨이 올라갈수록 중앙까지의
  길이 길어집니다. 미로의 색이 난이도를 알려 줍니다. 쉬운 레벨은 차가운 파란색, 그다음
  초록, 노랑, 가장 어려우면 빨강입니다. 레벨별 최고 기록이 저장됩니다.
- **슈퍼 게임(Super game)**: 매번 새 미로를 만드는 무한 모드로, 항상 가장 어려운
  크기(고리 10개)입니다. 레벨마다 후보 8개를 만들어 중앙까지 가장 긴 길을 가진 미로를
  고르기 때문에 쉬운 레벨이 없습니다. 최장 연속 기록이 저장됩니다.
- **공의 물리**: 공은 단단한 구체처럼 구릅니다. 구름 저항, 벽에 부딪혀 튕기는 반동,
  마찰이 있습니다. 자이로스코프도 반영되어 손목을 돌리면 공도 그 영향을 받습니다.
  중력, 탄성, 마찰, 진동 세기는 설정에서 조절할 수 있습니다.
- **화면과 소리**: 시계를 기울이면 벽이 함께 기울어 보이는 시차(패럴랙스) 효과, 강하게
  부딪힐 때의 짧은 진동, 메뉴의 8비트 음악, 마지막 레벨을 클리어하면 나오는 픽셀 아트
  엔딩이 있습니다.
- **10개 언어**: 영어, 러시아어, 스페인어, 프랑스어, 독일어, 포르투갈어, 이탈리아어,
  중국어(간체), 일본어, 한국어.
- **배터리 절약**: 시계를 가만히 들고 있으면 화면 갱신을 멈춥니다.

### 조작

시계를 기울여 공을 굴립니다. 탭하면 일시정지, 길게 누르면 현재 기울기가 기준(중립)이
됩니다.

## 설치

Wear OS 3 이상이 필요합니다. APK는
[Releases](https://github.com/Eastman1734/labyrinth/releases/latest)에서 받을 수 있습니다.
직접 설치하는 디버그 서명 빌드이며 Google Play 버전이 아닙니다.

시계에서 개발자 옵션과 무선 디버깅을 켠 다음, adb가 있는 컴퓨터에서 실행하세요.

```
adb pair <ip:페어링_포트> <코드>
adb connect <ip:포트>
adb install -r labyrinth-0.8.1.apk
```

Windows에서는 이 저장소의 `tools\install.ps1`도 사용할 수 있습니다.

## 라이선스

- 비상업적 사용과 테스트 목적은 무료입니다.
- 게임이 마음에 드신다면 사본당 1달러(USD)를 지불해 주세요.
- 기업, 법인 및 기타 단체: 저작자인 저와 체결한 계약과 그에 따른 대가 지급이 있는
  경우에만 사용할 수 있습니다.

지불이나 계약 논의는 제 GitHub 프로필([@Eastman1734](https://github.com/Eastman1734))로
연락해 주세요. 전체 조항은 [LICENSE.txt](LICENSE.txt)에 있으며, 그 내용이 우선합니다.

## 개발자용

이 프로젝트는 순수 Kotlin 코어(미로 생성기, 물리, 센서 입력)와 그 위의 Wear OS 앱으로
이루어져 있습니다. Windows에서는 `tools\`의 스크립트로 환경 점검, APK 빌드, 시계에 설치를
할 수 있습니다.

```powershell
.\tools\doctor.ps1     # 설치된 것과 빠진 것 확인
.\tools\build.ps1      # 코어 테스트 + 디버그 APK
.\tools\install.ps1 -Connect <ip:포트> -Logcat
```

자세한 내용(러시아어): [docs/dev-notes.ru.md](docs/dev-notes.ru.md)

## 추가 이미지

아래 이미지는 시계 스크린샷이 아니라, 게임의 코드(미로 생성기와 물리 엔진)로 직접
그린 것입니다.

30개 레벨 전체:

![30개 레벨 전체](docs/images/1-levels-overview.png)

슈퍼 게임 레벨:

![슈퍼 게임](docs/images/4-super-game.png)

<details>
<summary>더 보기</summary>

중앙으로 가는 길은 하나뿐입니다. 모든 미로는 완전한 미로여서, 바깥 고리에서 구멍까지
가는 길이 정확히 하나입니다.

![중앙으로 가는 길](docs/images/2-solution-path.png)

물리 엔진이 만든 공의 경로입니다. 기울기만으로 조종했습니다.

![공의 경로](docs/images/3-ball-physics-trail.png)

해답 길이는 캠페인을 거치며 늘어나고, 슈퍼 게임에서는 높은 수준을 유지합니다.

![해답 길이로 본 난이도](docs/images/5-difficulty-curve.png)

</details>

---

만든 사람: Alex Balin & Claude.
