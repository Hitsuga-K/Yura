package lesson4

import de.fabmax.kool.KoolApplication
import de.fabmax.kool.addScene
import de.fabmax.kool.math.Vec3f
import de.fabmax.kool.math.deg
import de.fabmax.kool.modules.ksl.KslPbrShader
import de.fabmax.kool.modules.ui2.*
import de.fabmax.kool.pipeline.ClearColorLoad
import de.fabmax.kool.scene.addColorMesh
import de.fabmax.kool.scene.defaultOrbitCamera
import de.fabmax.kool.util.Color
import de.fabmax.kool.util.Time
import java.io.File
import kotlin.random.Random

class GameState {
    val hp = mutableStateOf(100)
    val playerId = mutableStateOf("Player_1")
    val eventLog = mutableStateOf(listOf<String>())
}

sealed interface GameEvent {
    val playerId: String
}
data class DamageDealt(
    override val playerId: String,
    val amount: Int,
    val weapon: String
): GameEvent
data class QuestStepCompleted(
    override val playerId: String,
    val stepId: Int
) : GameEvent

class EventBus {
    private val listeners = mutableListOf<(GameEvent) -> Unit>()
    fun subscribe(l: (GameEvent) -> Unit) { listeners.add(l) }
    fun publish(e: GameEvent) { listeners.forEach { it(e) } }
}

class QuestSystem(private val bus: EventBus) {
    val progressByPlayer = mutableStateOf<Map<String, Int>>(emptyMap())

    fun getStep(pid: String): Int = progressByPlayer.value[pid] ?: 0

    fun completeStep(pid: String, currentStep: Int) {
        val next = currentStep + 1
        val newMap = progressByPlayer.value.toMutableMap()
        newMap[pid] = next
        progressByPlayer.value = newMap

        bus.publish(QuestStepCompleted(pid, currentStep))
    }
}

class SaveSystem(
    private val game: GameState,
    private val quest: QuestSystem
){
    val availableSaves = mutableStateOf<List<File>>(emptyList())

    fun refresh(pid: String) {
        val dir = File("saves").apply { if (!exists()) mkdirs() }
        availableSaves.value = dir.listFiles { _, name -> name.startsWith(pid) }?.toList() ?: emptyList()
    }

    fun save(pid: String) {
        val step = quest.progressByPlayer.value[pid] ?: 0
        val f = File("saves", "${pid}_manual.save")
        f.writeText("hp=${game.hp.value}\nstep=$step\npid=$pid")
        refresh(pid)
    }

    fun load(file: File) {
        val data = file.readLines().associate { it.substringBefore("=") to it.substringAfter("=") }
        game.hp.value = data["hp"]?.toIntOrNull() ?: 100
        val pid = data["pid"] ?: "Player_1"
        val step = data["step"]?.toIntOrNull() ?: 0

        val newMap = quest.progressByPlayer.value.toMutableMap()
        newMap[pid] = step
        quest.progressByPlayer.value = newMap
    }
}

fun rollCrit(chance: Float): Boolean {
    return Random.nextFloat() < chance
}

fun main() = KoolApplication {
    val game = GameState()
    val bus = EventBus()
    val quest = QuestSystem(bus)
    val saves = SaveSystem(game, quest)

    bus.subscribe { ev ->
        val logMsg = when(ev) {
            is DamageDealt -> "Урон ${ev.weapon}: ${ev.amount}"
            is QuestStepCompleted -> "Шаг ${ev.stepId} выполнен!"
            else -> ""
        }
        game.eventLog.value = (game.eventLog.value + "[${ev.playerId}] $logMsg").takeLast(8)
    }

    addScene {
        defaultOrbitCamera()
        addColorMesh {
            generate { cube { colored() } }
            onUpdate { transform.rotate(45f.deg * Time.deltaT, Vec3f.Z_AXIS) }
        }
    }

    addScene {
        setupUiScene(ClearColorLoad)
        addPanelSurface {
            modifier
                .align(AlignmentX.Start, AlignmentY.Top)
                .margin(16.dp)
                .width(400.dp)
                .background(RoundRectBackground(Color(0f, 0f, 0f, 0.8f), 12.dp))
                .padding(16.dp)

            Column(width = Grow.Std) {
                Text("Текущий: ${game.playerId.use()}") {
                    modifier.textColor(Color.WHITE).margin(bottom = 8.dp)
                }

                Text("HP: ${game.hp.use()}") {
                    modifier.textColor(Color.RED)
                }

                val currentPid = game.playerId.use()
                val step = quest.progressByPlayer.use()[currentPid] ?: 0
                Text("Прогресс квеста: $step") {
                    modifier.textColor(Color.GREEN).margin(bottom = 12.dp)
                }

                Button("смена игрока") {
                    modifier.width(Grow.Std).onClick {
                        game.playerId.value = if (game.playerId.value == "Player_1") "Player_2" else "Player_1"
                        saves.refresh(game.playerId.value)
                    }
                }

                Box(width = Grow.Std, height = 1.dp) {
                    modifier.background(RectBackground(Color.GRAY)).margin(vertical = 12.dp)
                }

                Text("Нанести урон:") { modifier.margin(bottom = 4.dp) }

                Row {
                    Button("Рука (1 / крит 5)") {
                        modifier.margin(end = 8.dp).onClick {
                            val isCrit = rollCrit(0.2f)
                            val d = if (isCrit) 5 else 1
                            val name = if (isCrit) "Рука (КРИТ!)" else "Рука"
                            bus.publish(DamageDealt(game.playerId.value, d, name))
                        }
                    }


                    Button("Тампон для алёны (7 / крит 18)") {
                        modifier.onClick {
                            val isCrit = rollCrit(0.2f)
                            val d = if (isCrit) 18 else 7
                            val name = if (isCrit) "Тампон для алёны (КРИТ!)" else "Тампон для алёны"
                            bus.publish(DamageDealt(game.playerId.value, d, name))
                        }
                    }
                }

                Box(width = Grow.Std, height = 1.dp) {
                    modifier.background(RectBackground(Color.GRAY)).margin(vertical = 12.dp)
                }

                Button("Get Tampon Dlya Aleni (Step $step)") {
                    modifier.width(Grow.Std).onClick {
                        quest.completeStep(game.playerId.value, step)
                    }
                }

                Button("Save Game") {
                    modifier.width(Grow.Std).margin(top = 4.dp).onClick {
                        saves.save(game.playerId.value)
                    }
                }

                Text("Ваши сохранения:") { modifier.margin(top = 12.dp, bottom = 4.dp) }
                val files = saves.availableSaves.use()
                if (files.isEmpty()) {
                    Text("Нет файлов") { modifier.textColor(Color.DARK_GRAY) }
                }
                files.forEach { file ->
                    Button(file.name) {
                        modifier.width(Grow.Std).margin(vertical = 2.dp).onClick {
                            saves.load(file)
                        }
                    }
                }

                Text("Лог событий:") { modifier.margin(top = 16.dp) }
                game.eventLog.use().forEach { line ->
                    Text(line) { modifier.font(sizes.smallText).textColor(Color.LIGHT_GRAY) }
                }
            }
        }
    }
}
