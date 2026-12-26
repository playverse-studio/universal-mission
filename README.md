# Universal Mission

개인 미션과 팀 미션을 관리하는 Fabric 모드 (Minecraft 1.21.1)

- 미션은 데이터팩 JSON으로 만들고 `/reload`로 다시 읽습니다.
- 미션 종류와 보상 종류는 다른 모드가 코드로 등록할 수 있습니다.
- [Universal Nickname](https://github.com/playverse-studio/universal-nickname)과 Fabric Language Kotlin이 필요합니다.
- [Universal Team](https://github.com/playverse-studio/universal-team)은 선택입니다. 없으면 개인 미션만 작동합니다.
- [ModernUI](https://github.com/playverse-studio/ModernUI-MC)는 선택입니다. 클라이언트에 있으면 미션 화면을 쓸 수 있고, 없으면 채팅으로 보여줍니다.

## 미션 만들기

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

### 기본 보상 종류

| 종류 | 항목 | 팀 미션일 때 |
|---|---|---|
| `LEVEL`, `EXPERIENCE` | `amount` | 팀원마다 |
| `ITEM` | `id`, `count`, `components` | 팀원마다 |
| `COMMAND` | `command` (받는 사람은 `@s`), `text` (미션 화면에 보여줄 보상 이름) | 팀원마다 |
| `POINT` | `amount` | 팀 점수로 한 번 |

접속하지 않은 팀원은 다음에 접속할 때 받습니다.

## 명령어

`/missions` 대신 `/미션`도 쓸 수 있습니다.

| 명령어 | 설명 |
|---|---|
| `/missions` | 미션 화면 열기 (`G` 키로도 열림) |
| `/missions rank` | 개인, 팀 포인트 순위 |
| `/missions reset <미션>` | 미션 하나 초기화 (관리자) |
| `/missions resetall` | 모든 진행도와 포인트 초기화 (관리자) |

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

`Missions`로 진행도와 포인트를 다루고, `MissionEvents.COMPLETED`로 완료를 감지합니다.

### 의존성 추가

`build.gradle.kts`

```kotlin
repositories {
	maven("https://jitpack.io")
}

dependencies {
	modImplementation("com.github.playverse-studio:universal-mission:1.0.0")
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
