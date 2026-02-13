package lesson18

import de.fabmax.kool.KoolApplication
import de.fabmax.kool.addScene
import de.fabmax.kool.math.Vec3f
import de.fabmax.kool.math.deg
import de.fabmax.kool.scene.*
import de.fabmax.kool.modules.ksl.KslPbrShader
import de.fabmax.kool.util.Color
import de.fabmax.kool.util.Time
import de.fabmax.kool.pipeline.ClearColorLoad
import de.fabmax.kool.modules.ui2.*
import java.io.File

enum class ItemType {
    WEAPON,
    ARMOR,
    POTION,
    POWERT
}

data class Item(
    val id: String,
    val name: String,
    val type: ItemType,
    val maxStack: Int,
    val power: Int
)

data class ItemStack(
    val item: Item,
    val count: Int
)

class GameState() {
    val playerId = mutableStateOf("Player")
    val hp = mutableStateOf(100)
    val gold = mutableStateOf(0)
    val attack = mutableStateOf(10)

    val potionTicksLeft = mutableStateOf(0)
    val regenTicksLeft = mutableStateOf(0)

    val dummyHp = mutableStateOf(50)

    val hotbar = mutableStateOf(
        List<ItemStack?>(9) { null }
    )
    val selectedSlot = mutableStateOf(0)
    val eventLog = mutableStateOf<List<String>>(emptyList())
}

val HEALING_POTION = Item(
    "potion_heal",
    "Healing Potion",
    ItemType.POTION,
    12,
    0
)

val SWORD = Item(
    "sword",
    "Sword",
    ItemType.WEAPON,
    1,
    10
)

sealed interface GameEvent {
    val playerId: String
}

data class ItemAdded(
    override val playerId: String,
    val itemId: String,
    val countAdded: Int,
    val leftover: Int
) : GameEvent

data class ItemUsed(
    override val playerId: String,
    val itemId: String
) : GameEvent

data class DamageDealt(
    override val playerId: String,
    val targetId: String,
    val amount: Int
) : GameEvent

data class EffectApplied(
    override val playerId: String,
    val effectId: String,
    val ticks: Int
) : GameEvent

data class QuestStepCompleted(
    override val playerId: String,
    val questId: String,
    val stepIndex: Int
) : GameEvent

typealias Listener = (GameEvent) -> Unit

class EventBus {
    private val listeners = mutableListOf<Listener>()

    fun subscribe(listener: Listener) {
        listeners.add(listener)
    }

    fun publish(event: GameEvent) {
        for (listener in listeners) {
            listener(event)
        }
    }
}

class QuestSystem(
    private val bus: EventBus
) {
    val questId = "g_training"
    val progressByPlayer = mutableStateOf<Map<String, Map<String, Int>>>(emptyMap())

    init {
        bus.subscribe { event ->
            handleEvent(event)
        }
    }

    private fun getStep(playerId: String, questId: String = this.questId): Int {
        return progressByPlayer.value[playerId]?.get(questId) ?: 0
    }

    private fun setStep(playerId: String, step: Int, questId: String = this.questId) {
        val newMap = progressByPlayer.value.toMutableMap()
        val playerQuests = newMap[playerId]?.toMutableMap() ?: mutableMapOf()
        playerQuests[questId] = step
        newMap[playerId] = playerQuests
        progressByPlayer.value = newMap.toMap()
    }

    private fun completeStep(playerId: String, stepIndex: Int) {
        setStep(playerId, stepIndex + 1)
        bus.publish(
            QuestStepCompleted(
                playerId,
                questId,
                stepIndex
            )
        )
    }

    private fun handleEvent(event: GameEvent) {
        val player = event.playerId
        val step = getStep(player)

        if (step >= 2) return

        when (event) {
            is ItemAdded -> {
                if (step == 0 && event.itemId == SWORD.id) {
                    completeStep(player, 0)
                }
            }
            is DamageDealt -> {
                if (step == 1 && event.targetId == "dummy") {
                    completeStep(player, 1)
                }
            }
            else -> {}
        }
    }
}

fun putIntoSlot(
    slots: List<ItemStack?>,
    slotIndex: Int,
    item: Item,
    addCount: Int
): Pair<List<ItemStack?>, Int> {
    val newSlots = slots.toMutableList()
    val current = newSlots[slotIndex]

    if (current == null) {
        val count = minOf(addCount, item.maxStack)
        newSlots[slotIndex] = ItemStack(item, count)
        val leftOver = addCount - count
        return Pair(newSlots, leftOver)
    }

    if (current.item.id == item.id && item.maxStack > 1) {
        val freeSpace = item.maxStack - current.count
        val toAdd = minOf(addCount, freeSpace)
        newSlots[slotIndex] = ItemStack(item, current.count + toAdd)
        val leftOver = addCount - toAdd
        return Pair(newSlots, leftOver)
    }
    return Pair(newSlots, addCount)
}

fun useSelected(
    slots: List<ItemStack?>,
    slotIndex: Int
): Pair<List<ItemStack?>, ItemStack?> {
    val newSlots = slots.toMutableList()
    val current = newSlots[slotIndex] ?: return Pair(newSlots, null)

    val newCount = current.count - 1

    if (newCount <= 0) {
        newSlots[slotIndex] = null
    } else {
        newSlots[slotIndex] = ItemStack(current.item, newCount)
    }
    return Pair(newSlots, current)
}

fun pushLog(game: GameState, text: String) {
    val old = game.eventLog.value
    val updated = old + text
    game.eventLog.value = updated.takeLast(20)
}

fun calculateDamage(stack: ItemStack?): Int {
    return if (stack?.item?.type == ItemType.WEAPON) {
        (7..18).random()
    } else {
        (1..5).random()
    }
}

data class SaveData(
    val playerId: String,
    val hp: Int,
    val gold: Int,
    val attack: Int,
    val potionTicksLeft: Int,
    val regenTicksLeft: Int,
    val dummyHp: Int,
    val hotbar: List<ItemStack?>,
    val selectedSlot: Int,
    val questProgress: Int
)

fun saveGame(game: GameState, quest: QuestSystem, fileName: String) {
    val savesDir = File("saves")
    if (!savesDir.exists()) {
        savesDir.mkdir()
    }

    val saveData = SaveData(
        playerId = game.playerId.value,
        hp = game.hp.value,
        gold = game.gold.value,
        attack = game.attack.value,
        potionTicksLeft = game.potionTicksLeft.value,
        regenTicksLeft = game.regenTicksLeft.value,
        dummyHp = game.dummyHp.value,
        hotbar = game.hotbar.value,
        selectedSlot = game.selectedSlot.value,
        questProgress = quest.progressByPlayer.value[game.playerId.value]?.get(quest.questId) ?: 0
    )

    File("saves/$fileName.txt").writeText(
        """
        playerId=${saveData.playerId}
        hp=${saveData.hp}
        gold=${saveData.gold}
        attack=${saveData.attack}
        potionTicks=${saveData.potionTicksLeft}
        regenTicks=${saveData.regenTicksLeft}
        dummyHp=${saveData.dummyHp}
        selectedSlot=${saveData.selectedSlot}
        questProgress=${saveData.questProgress}
        """.trimIndent()
    )
}

fun loadGame(game: GameState, quest: QuestSystem, fileName: String) {
    val file = File("saves/$fileName.txt")
    if (!file.exists()) return

    val lines = file.readLines()
    val data = mutableMapOf<String, String>()

    for (line in lines) {
        val parts = line.split("=")
        if (parts.size == 2) {
            data[parts[0]] = parts[1]
        }
    }

    game.playerId.value = data["playerId"] ?: "Player"
    game.hp.value = data["hp"]?.toIntOrNull() ?: 100
    game.gold.value = data["gold"]?.toIntOrNull() ?: 0
    game.attack.value = data["attack"]?.toIntOrNull() ?: 10
    game.potionTicksLeft.value = data["potionTicks"]?.toIntOrNull() ?: 0
    game.regenTicksLeft.value = data["regenTicks"]?.toIntOrNull() ?: 0
    game.dummyHp.value = data["dummyHp"]?.toIntOrNull() ?: 50
    game.selectedSlot.value = data["selectedSlot"]?.toIntOrNull() ?: 0

    val questProgress = data["questProgress"]?.toIntOrNull() ?: 0
    val currentProgress = quest.progressByPlayer.value.toMutableMap()
    val playerQuests = currentProgress[game.playerId.value]?.toMutableMap() ?: mutableMapOf()
    playerQuests[quest.questId] = questProgress
    currentProgress[game.playerId.value] = playerQuests
    quest.progressByPlayer.value = currentProgress
}

fun getSaveFiles(): List<String> {
    val savesDir = File("saves")
    if (!savesDir.exists()) return emptyList()
    return savesDir.listFiles()?.filter { it.isFile && it.extension == "txt" }?.map { it.nameWithoutExtension } ?: emptyList()
}

fun main() = KoolApplication {
    val game = GameState()
    val bus = EventBus()
    val quest = QuestSystem(bus)

    bus.subscribe { event ->
        val line = when (event) {
            is ItemAdded -> "ItemAdded: ${event.itemId} + ${event.countAdded} осталось: ${event.leftover}"
            is ItemUsed -> "ItemUsed: ${event.itemId}"
            is DamageDealt -> "DamageDealt: ${event.amount} - ${event.targetId}"
            is EffectApplied -> "EffectApplied: ${event.effectId} + ${event.ticks}"
            is QuestStepCompleted -> "QuestStepCompleted: ${event.questId} шаг: ${event.stepIndex + 1}"
            else -> ""
        }
        pushLog(game, "[${event.playerId}] $line")
    }

    addScene {
        defaultOrbitCamera()

        addColorMesh {
            generate { cube { colored() } }

            shader = KslPbrShader {
                color { vertexColor() }
                metallic(0.8f)
                roughness(0.3f)
            }

            onUpdate {
                transform.rotate(45f.deg * Time.deltaT, Vec3f.Z_AXIS)
            }
        }
        lighting.singleDirectionalLight {
            setup(Vec3f(-1f, -1f, -1f))
            setColor(Color.WHITE, 5f)
        }
        var potionTimeSec = 0f
        var regenTimeSec = 0f
        onUpdate {
            if (game.potionTicksLeft.value > 0f) {
                potionTimeSec += Time.deltaT
                if (potionTimeSec >= 1f) {
                    potionTimeSec = 0f
                    game.potionTicksLeft.value -= 1
                    game.hp.value = (game.hp.value - 2).coerceAtLeast(0)
                }
            } else {
                potionTimeSec = 0f
            }

            if (game.regenTicksLeft.value > 0f) {
                regenTimeSec += Time.deltaT
                if (regenTimeSec >= 1f) {
                    regenTimeSec = 0f
                    game.regenTicksLeft.value -= 1
                    game.hp.value = (game.hp.value + 1).coerceAtLeast(0)
                }
            } else {
                regenTimeSec = 0f
            }
        }
    }

    addScene {
        setupUiScene(ClearColorLoad)
        addPanelSurface {
            modifier
                .align(AlignmentX.Start, AlignmentY.Top)
                .margin(16.dp)
                .background(RoundRectBackground(Color(0f, 0f, 0f, 0.6f), 14.dp))

            Column {
                Text("Игрок: ${game.playerId.use()}") {}
                Text("HP: ${game.hp.use()}") {
                    modifier.margin(bottom = sizes.gap)
                }
                Text("Отравление: ${game.potionTicksLeft.use()}   | regen: ${game.regenTicksLeft.use()}") {}
                Text("Hp манекена: ${game.dummyHp.use()}") {
                    modifier.margin(bottom = sizes.gap)
                }
                val progress = quest.progressByPlayer.use()[game.playerId.use()]?.get(quest.questId) ?: 0
                val questText = when (progress) {
                    0 -> "квест: найти меч"
                    1 -> "квест: ударить манекена"
                    else -> "квест выполнен"
                }
                Text(questText) {
                    modifier.margin(bottom = sizes.gap)
                }

                Row {
                    modifier.margin(top = 6.dp)
                    val slots = game.hotbar.use()
                    val select = game.selectedSlot.use()

                    for (i in 0 until 9) {
                        val isSelected = (i == select)
                        Box {
                            modifier
                                .size(44.dp, 44.dp)
                                .margin(end = 5.dp)
                                .background(
                                    RoundRectBackground(
                                        if (isSelected) Color(0.2f, 0.6f, 1f, 0.8f) else Color(0f, 0f, 0f, 0.35f),
                                        8.dp
                                    )
                                )
                                .onClick {
                                    game.selectedSlot.value = i
                                }

                            val stack = slots[i]
                            if (stack == null) {
                                Text(" ") {}
                            } else {
                                Column {
                                    modifier.padding(6.dp)
                                    Text("${stack.item.name}") {
                                        modifier.font(sizes.smallText)
                                    }
                                    Text("x${stack.count}") {
                                        modifier.font(sizes.smallText)
                                    }
                                }
                            }
                        }
                    }
                }

                Row {
                    modifier.margin(top = 6.dp)

                    Button("получить зелье") {
                        modifier
                            .margin(end = 8.dp)
                            .onClick {
                                val idx = game.selectedSlot.value
                                val pid = game.playerId.value
                                val (updated, used) = putIntoSlot(game.hotbar.value, idx, HEALING_POTION, 6)
                                game.hotbar.value = updated
                                bus.publish(ItemAdded(pid, HEALING_POTION.id, 6, used))
                            }
                    }
                    Button("получить меч") {
                        modifier
                            .margin(end = 8.dp)
                            .onClick {
                                val idx = game.selectedSlot.value
                                val pid = game.playerId.value
                                val (updated, used) = putIntoSlot(game.hotbar.value, idx, SWORD, 1)
                                game.hotbar.value = updated
                                bus.publish(ItemAdded(pid, SWORD.id, 1, used))
                            }
                    }
                    Button("использовать выбранное") {
                        modifier.onClick {
                            val idx = game.selectedSlot.value
                            val pid = game.playerId.value
                            val (updateSlots, used) = useSelected(game.hotbar.value, idx)
                            game.hotbar.value = updateSlots

                            if (used != null) {
                                bus.publish(ItemUsed(pid, used.item.id))
                                if (used.item.type == ItemType.POTION) {
                                    game.regenTicksLeft.value += 5
                                    bus.publish(EffectApplied(pid, "regen", 5))
                                }
                                game.hp.value = (game.hp.value + 20).coerceAtMost(100)
                            }
                        }
                    }
                }

                Row {
                    modifier.margin(top = 6.dp)

                    Button("налжить яд") {
                        modifier.onClick {
                            val pid = game.playerId.value
                            game.potionTicksLeft.value += 5
                            bus.publish(EffectApplied(pid, "poison", 5))
                        }
                    }
                    Button("атаковать") {
                        modifier.onClick {
                            val idx = game.selectedSlot.value
                            val pid = game.playerId.value
                            val stack = game.hotbar.value[idx]

                            val dmg = calculateDamage(stack)
                            game.dummyHp.value = (game.dummyHp.value - dmg).coerceAtLeast(0)

                            pushLog(game, "[${pid}] Нанесено $dmg урона")
                            bus.publish(DamageDealt(pid, "dummy", dmg))
                        }
                    }
                    Button("сменить персонажа") {
                        modifier.margin(start = 8.dp).onClick {
                            game.playerId.value = if (game.playerId.value == "Player") "Oleg" else "Player"
                        }
                    }
                }

                Row {
                    modifier.margin(top = 6.dp)

                    Button("сохранить игру") {
                        modifier.margin(end = 8.dp).onClick {
                            val fileName = "${game.playerId.value}_${System.currentTimeMillis()}"
                            saveGame(game, quest, fileName)
                            pushLog(game, "Игра сохранена как $fileName")
                        }
                    }
                }

                Text("Сохранения:") {
                    modifier.margin(top = sizes.gap)
                }

                val saveFiles = getSaveFiles()
                for (saveFile in saveFiles.take(5)) {
                    Button(saveFile) {
                        modifier
                            .margin(bottom = 4.dp)
                            .onClick {
                                loadGame(game, quest, saveFile)
                                pushLog(game, "Загружено сохранение: $saveFile")
                            }
                    }
                }

                Text("Лог событий:") {
                    modifier.margin(top = sizes.gap)
                }

                val logLines = game.eventLog.use()
                for (line in logLines) {
                    Text(line) { modifier.font(sizes.smallText) }
                }
            }
        }
    }
}