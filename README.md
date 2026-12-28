# Universal Mission

개인 미션과 팀 미션을 관리하는 Fabric 모드 (Minecraft 1.21.1)

- 미션은 게임 안의 에디터나 데이터팩 JSON으로 만듭니다.
- 개인, 팀 미션 외에 팀원 여러 명이 각각 달성해야 하는 협력 미션을 만들 수 있습니다.
- 미션을 폴더로 묶고, 폴더째로 켜고 끌 수 있습니다.
- 누가 무엇을 완료했고 몇 점을 기여했는지 기록합니다. 잘못된 완료는 취소할 수 있습니다.
- 미션 종류와 보상 종류는 다른 모드가 코드로 등록할 수 있습니다.
- [Universal Nickname](https://github.com/playverse-studio/universal-nickname), [Universal Config](https://github.com/playverse-studio/universal-config), Fabric Language Kotlin이 필요합니다.
- [Universal Team](https://github.com/playverse-studio/universal-team)은 선택입니다. 없으면 개인 미션만 작동합니다.
- [Universal Window](https://github.com/playverse-studio/universal-window)는 선택입니다. 클라이언트에 있으면 미션 창을 쓸 수 있고, 없으면 채팅으로 보여줍니다.

![미션 창](docs/missions.png)

## 미션 만들기

### 에디터

![미션 에디터](docs/editor.png)

`/missions edit` 또는 미션 화면의 `편집` 버튼으로 엽니다. 관리자(권한 레벨 2)만 쓸 수 있고, 클라이언트에 Universal Window가 필요합니다.

- 저장하면 `/reload` 없이 바로 적용됩니다.
- `<월드>/universal_mission/missions/<네임스페이스>/<이름>.json`에 저장합니다.
- 데이터팩 미션을 고치면 그 월드에서만 바뀌고, `원래대로`를 누르면 데이터팩 내용으로 돌아갑니다.

### 데이터팩

`/reload`로 다시 읽습니다.

`data/<네임스페이스>/mission/<이름>.json`

```json
{
  "name": "나무꾼",
  "description": "원목을 캐서 모으세요",
  "scope": "PERSONAL",
  "type": "BLOCK_BREAK",
  "target": "#minecraft:logs",
  "count": 64,
  "repeatable": false,
  "rewards": [
    { "type": "LEVEL", "amount": 5 },
    { "type": "ITEM", "id": "minecraft:diamond", "count": 3 },
    { "type": "POINT", "amount": 100 }
  ]
}
```

| 항목 | 설명 | 기본값 |
|---|---|---|
| `name` | 표시할 이름 | 필수 |
| `folder` | 폴더 경로. 예: `1부/포획` | 파일이 들어 있는 폴더 |
| `description` | 미션 화면에 보여줄 설명 | 없음 |
| `scope` | `PERSONAL`(개인), `TEAM`(팀원이 진행도 공유) | `PERSONAL` |
| `type` | 미션 종류 | 필수 |
| `target` | 대상. 배열이면 그중 아무거나 | 전부 인정 |
| `count` | 목표 횟수 | `1` |
| `repeatable` | 완료 후 다시 시작 | `false` |
| `rewards` | 보상 목록 | 필수 |

잘못된 미션은 건너뛰고 서버 로그에 이유를 남깁니다.

### 기본 미션 종류

| 종류 | 설명 | `target` |
|---|---|---|
| `ENTITY_KILL` | 엔티티 처치 | `minecraft:zombie`, `#태그` |
| `BLOCK_BREAK` | 블록 캐기 (크리에이티브 제외) | `minecraft:diamond_ore`, `#태그` |
| `ITEM_CRAFT` | 아이템 제작 | `minecraft:bread`, `#태그` |
| `STAT` | 마인크래프트 통계 증가 | `minecraft:fish_caught`, `minecraft:walk_one_cm` 등 (필수) |
| `BIOME_VISIT` | 바이옴 방문 | `minecraft:desert`, `#태그` |
| `STRUCTURE_VISIT` | 구조물 안에 들어가기 | `minecraft:village_plains`, `#태그` |
| `LOCATION_VISIT` | 좌표 근처 도착 (`count`는 1로) | `minecraft:overworld 100 64 200 16` (차원, 좌표, 반경) |

### 추가 항목

| 항목 | 설명 |
|---|---|
| `"scope": "COOP"`, `"members": 3` | 팀원 3명이 각각 `count`만큼 달성하면 팀이 완료. 달성 기록은 당시 팀에 남음 |
| `"distinct": true` | 같은 대상은 한 번만 셈 (예: 포켓몬 20종). `STAT`, `LOCATION_VISIT`에는 쓸 수 없음 |
| `"hidden": true` | 진행하기 전까지 보이지 않음 |

`COOP`과 `distinct`는 `repeatable`과 함께 쓸 수 없습니다.

### 기본 보상 종류

| 종류 | 항목 | 팀 미션일 때 |
|---|---|---|
| `LEVEL`, `EXPERIENCE` | `amount` | 팀원마다 |
| `ITEM` | `id`, `count`, `components` | 팀원마다 |
| `COMMAND` | `command` (받는 사람은 `@s`), `text` (미션 화면에 보여줄 보상 이름) | 팀원마다 |
| `POINT` | `amount` | 팀 점수로 한 번 |

접속하지 않은 팀원은 다음에 접속할 때 받습니다.

완료하면 플레이어 주변에 파티클과 폭죽이 나옵니다. 폭죽은 피해를 주지 않고, 반복 미션은 폭죽 없이 파티클만 나옵니다.

## 폴더

미션은 파일처럼 폴더에 넣습니다. 에디터의 `폴더` 칸에 `1부/포획`처럼 쓰면 `1부` 안에 `포획` 폴더가 생깁니다. 이름에 `:`은 쓸 수 없습니다.

에디터 목록의 스위치나 `/missions on`, `/missions off`로 켜고 끕니다.

- 폴더를 켜거나 끄면 안에 있는 폴더와 미션이 모두 바뀝니다. 그 뒤에 미션 하나만 따로 바꿀 수도 있습니다.
- 꺼진 폴더에 새로 만든 미션은 꺼진 채로 시작합니다. 다음에 쓸 미션을 미리 만들어 둘 때 씁니다.
- 꺼진 미션은 플레이어에게 보이지 않고 진행되지 않습니다. 그동안의 진행도와 포인트는 남습니다.

## 기록과 기여도

완료와 포인트 변화를 모두 `<월드>/universal_mission/log.jsonl`에 바로 기록합니다. 포인트와 완료 여부는 1초 안에, 진행도는 30초마다 저장하므로 서버가 갑자기 꺼져도 거의 남습니다.

팀 포인트의 기여도는 이렇게 나눕니다.

| 미션 | 기여도 |
|---|---|
| 개인 미션 (포인트가 팀에 쌓일 때) | 완료한 사람이 전부 |
| 팀 미션 | 각자 진행한 양에 비례 |
| 협력 미션 | 완료 때까지 달성한 팀원이 똑같이 |
| 관리자가 준 포인트 | 아무에게도 안 줌 |

기록을 취소하면 포인트가 돌아가고 그 미션을 다시 할 수 있습니다. 이미 받은 아이템과 경험치는 회수하지 않습니다.

## HUD

화면 오른쪽에 진행 중인 미션을 최대 5개(서버 설정에서 1~10개로 변경), 화면 높이에 맞는 만큼 보여줍니다. 최근에 진행한 미션이 맨 위에 오고 설명과 보상까지 나옵니다. 나머지는 할 일과 진행도만 나옵니다. 막대 색은 개인 미션이 초록색, 팀 미션이 하늘색이고 설정에서 바꿀 수 있습니다. 서버가 스코어보드 사이드바를 쓰면 그 위나 아래로 비켜납니다.

`H` 키로 켜고 끄고, `[`와 `]` 키로 크기를 50~200% 사이에서 조절합니다. 미션 화면의 크기는 화면 아래쪽의 `−`, `+` 버튼으로 따로 조절합니다. 창이 작으면 최대 크기가 줄어듭니다. 키는 조작 설정에서 바꿀 수 있고, 설정은 다음에 접속해도 유지됩니다. Universal Window가 없어도 작동합니다.

## 설정

[Universal Config](https://github.com/playverse-studio/universal-config)의 설정 창이나 `/configs`로 바꿉니다.

| 항목 | 설명 |
|---|---|
| `hud.enabled`, `hud.size`, `hud.personal_color`, `hud.team_color` | HUD 표시, 크기, 색 (내 설정) |
| `window.size` | 미션 창 크기 (내 설정) |
| `hud.entries` | HUD에 보여줄 미션 수 (서버 설정) |
| `missions.celebration` | 완료 효과: `fireworks`, `particles`, `none` (서버 설정) |

1.0.0에서 쓰던 `universal_mission-client.json`은 자동으로 옮겨집니다.

## 창 바꾸기

미션 창과 에디터의 배치는 `assets/universal_mission/window/`의 `missions.json`, `editor.json`에 있고, 리소스팩으로 바꿀 수 있습니다. `style`을 `material_light`로 바꾸면 밝은 창이 됩니다. 색은 Universal Window의 [스타일](https://github.com/playverse-studio/universal-window#스타일)을 따릅니다.

## 명령어

| 명령어 | 설명 |
|---|---|
| `/missions` | 미션 화면 열기 (`G` 키로도 열림) |
| `/missions rank` | 개인, 팀 포인트 순위 |
| `/missions edit` | 미션 에디터 열기 (관리자) |
| `/missions reset <미션>` | 미션 하나 초기화 (관리자) |
| `/missions resetall` | 모든 진행도, 포인트, 기록 초기화. 기록 파일은 다른 이름으로 남음 (관리자) |
| `/missions tree` | 폴더와 미션 목록, 켜고 끄기 (관리자) |
| `/missions on\|off <폴더 또는 미션 ID>` | 켜기, 끄기. `/`는 전부. (관리자) |
| `/missions complete <미션> <팀 또는 플레이어>` | 강제 완료하고 보상 주기 (관리자) |
| `/missions points <팀> <점수> [이유]` | 포인트 더하기. 음수면 빼기 (관리자) |
| `/missions log`, `/missions log page <쪽>` | 완료와 포인트 기록 (관리자) |
| `/missions log of <팀 또는 플레이어> [쪽]` | 한 팀이나 한 사람의 기록 (관리자) |
| `/missions cancel <번호>` | 기록 취소 (관리자) |
| `/missions contributions [팀]` | 팀원별 기여도 (관리자) |

## API

모드 초기화 때 등록하면 됩니다. 미션 파일은 서버가 켜질 때 읽으므로 모드 로드 순서는 상관없습니다.

```kotlin
object PokemonCatch : MissionType<Pokemon> {
    override fun matcher(target: String): Predicate<Pokemon> = Predicate(PokemonProperties.parse(target)::matches)

    override fun listen() {
        CobblemonEvents.POKEMON_CAPTURED.subscribe { Missions.progress(this, it.player, it.pokemon) }
    }
}

MissionTypes.register("POKEMON_CATCH", PokemonCatch)
```

```kotlin
RewardTypes.register("HEAL") { json, registries ->
    val amount = json.get("amount").asFloat
    object : Reward {
        override fun give(player: ServerPlayer) = player.heal(amount)
        override fun describe() = Component.literal("체력 회복")
    }
}
```

`MissionType.suggestTargets()`를 구현하면 에디터가 대상을 추천합니다. 종류 이름은 언어 파일의 `universal_mission.type.<ID>`, `universal_mission.reward.<ID>`로 정합니다.

HUD의 할 일 문구는 `universal_mission.objective.<ID>`(예: `"%s 포획하기"`)에 `MissionType.describeTarget()`이 돌려준 대상 이름을 넣어 만듭니다.

`Missions.hasPersonalPoints = false`로 두면 개인 미션의 포인트도 소속 팀에 쌓이고, 개인 포인트와 순위는 보이지 않습니다. `distinct`를 지원하려면 `DistinctMissionType`을 구현합니다.

`Missions.setFolderEnabled("1부", true)`로 폴더를 켜고, `Missions.records`와 `Missions.getContributions(team)`으로 기록과 기여도를 읽습니다.

`Missions`로 진행도와 포인트를 다루고, `MissionEvents.COMPLETED`로 완료를 감지합니다.

### 의존성 추가

`build.gradle.kts`

```kotlin
repositories {
	maven("https://jitpack.io")
}

dependencies {
	modImplementation("com.github.playverse-studio:universal-mission:1.1.1")
}
```

`fabric.mod.json`

```json
"depends": { "universal_mission": "*" }
```

## 빌드

관련 모드가 옆 폴더에 있으면 그 소스를 쓰고, 없으면 JitPack 등에서 받습니다.

```
./gradlew build
```
