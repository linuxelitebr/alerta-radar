package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEngineTest {
    private val lat = -23.0
    private val lon = -46.0

    private fun point(
        forward: Double = 0.0, right: Double = 0.0,
        type: AlertType = AlertType.FIXED_CAMERA, limit: Int? = 60,
    ) = move(lat, lon, 0.0, forward, right).let { AlertPoint(it.first, it.second, type, limit) }

    private fun engine(vararg points: AlertPoint, config: AlertConfig = AlertConfig(arrivalBeep = false)) =
        AlertEngine(AlertIndex(points.toList()), config)

    @Test
    fun `avisa uma vez com antecedencia proporcional a velocidade`() {
        val slow = engine(point()).drive(lat, lon, 0.0, 60.0).single()
        val fast = engine(point(limit = 110)).drive(lat, lon, 0.0, 110.0).single()
        assertEquals(250.0, slow.distance, 20.0)
        assertEquals(458.0, fast.distance, 35.0)
    }

    @Test
    fun `segundo aviso quando continua acima do limite`() {
        val events = engine(point()).drive(lat, lon, 0.0, 90.0)
        assertTrue((events[0] as AlertEvent.Approaching).overLimit)
        assertTrue(events[1] is AlertEvent.SlowDown)
        assertEquals(2, events.size)
    }

    @Test
    fun `radar da pista contraria so se cala com sentido certo`() {
        val loud = engine(point()).drive(lat, lon, 0.0, 60.0)
        for (heading in listOf(0, 45, 134, 226, 359)) {
            assertEquals("$heading", loud.size, engine(point().copy(heading = heading)).drive(lat, lon, 0.0, 60.0).size)
        }
        for (heading in listOf(136, 180, 224)) {
            val engine = engine(point().copy(heading = heading), config = AlertConfig(progressiveBeeps = true))
            assertEquals("$heading", emptyList<AlertEvent>(), engine.drive(lat, lon, 0.0, 90.0))
        }
        // Ao lado, um radar sem sentido continua avisando.
        assertEquals(loud.size, engine(point(right = 10.0).copy(heading = 180), point()).drive(lat, lon, 0.0, 60.0).size)
    }

    @Test
    fun `depois do aviso, uma curva nao cala o radar`() {
        val engine = engine(point().copy(heading = 130), config = AlertConfig(progressiveBeeps = true))
        fun at(meters: Double, heading: Double): EngineResult {
            val (y, x) = move(lat, lon, 0.0, meters)
            return engine.update(Fix(y, x, 20.0, heading, 5.0))
        }
        assertEquals(1, at(-250.0, 0.0).events.size)
        assertTrue(at(-230.0, 350.0).proximity != null)
    }

    @Test
    fun `bipe de chegada so dentro do limite e so em fiscalizacao`() {
        val on = AlertConfig()
        val within = engine(point(), config = on).drive(lat, lon, 0.0, 55.0)
        assertTrue(within[1] is AlertEvent.Arriving)
        assertEquals(2, within.size)
        assertNull(Phrases.of(within[1]))
        val over = engine(point(), config = on).drive(lat, lon, 0.0, 90.0)
        assertTrue(over[1] is AlertEvent.SlowDown)
        assertEquals(2, over.size)
        val bump = engine(point(type = AlertType.SPEED_BUMP, limit = null), config = on).drive(lat, lon, 0.0, 40.0)
        assertEquals(1, bump.size)
    }

    @Test
    fun `aviso dado em cima do ponto nao repete o bipe`() {
        val events = engine(point(), config = AlertConfig()).drive(lat, lon, 0.0, 50.0, from = -90.0)
        assertEquals(1, events.size)
    }

    private fun stages(kmh: Double, config: AlertConfig, type: AlertType = AlertType.FIXED_CAMERA): List<Int?> {
        val engine = engine(point(type = type), config = config)
        return generateSequence(-600.0) { it + kmh / 3.6 }.takeWhile { it < 100 }.map {
            val (y, x) = move(lat, lon, 0.0, it)
            engine.update(Fix(y, x, kmh / 3.6, 0.0)).proximity?.stage
        }.toList()
    }

    @Test
    fun `bipes progressivos so aumentam e param ao passar`() {
        val config = AlertConfig(progressiveBeeps = true)
        for (kmh in listOf(40.0, 80.0, 120.0)) {
            val all = stages(kmh, config)
            val heard = all.filterNotNull()
            assertEquals("A $kmh km/h", heard.sorted(), heard)
            assertEquals("A $kmh km/h", (1..AlertEngine.PROXIMITY_STAGES).toList(), heard.distinct())
            assertNull(all.last())
        }
        assertTrue(stages(80.0, AlertConfig()).all { it == null })
        assertTrue("Trânsito lento", stages(15.0, config).all { it == null })
        assertTrue("Lombada", stages(40.0, config, AlertType.SPEED_BUMP).all { it == null })
    }

    @Test
    fun `pico dos bipes chega na distancia escolhida`() {
        for (peak in listOf(50, 100, 200)) {
            for (kmh in listOf(40.0, 60.0, 110.0)) {
                val step = kmh / 3.6
                val config = AlertConfig(progressiveBeeps = true, peakMeters = peak)
                val index = stages(kmh, config).indexOf(AlertEngine.PROXIMITY_STAGES)
                val distance = 600.0 - index * step
                assertTrue("$peak m a $kmh km/h: $distance", distance >= peak && distance <= peak + 1.1 * step)
            }
        }
    }

    @Test
    fun `com bipes progressivos a fala para reduzir vem antes do pico`() {
        val events = engine(point(), config = AlertConfig(progressiveBeeps = true)).drive(lat, lon, 0.0, 90.0)
        assertTrue(events[1] is AlertEvent.SlowDown)
        assertTrue("${events[1].distance}", events[1].distance > 100 + 25 * 4)
        assertTrue(events[0].distance - events[1].distance > 25 * 5)
    }

    @Test
    fun `sirene so acima do limite e para ao reduzir`() {
        val config = AlertConfig(progressiveBeeps = true)
        fun alarms(vararg kmh: Double, type: AlertType = AlertType.FIXED_CAMERA, limit: Int? = 60): List<Boolean?> {
            val engine = engine(point(type = type, limit = limit), config = config)
            return kmh.mapIndexed { i, speed ->
                val (y, x) = move(lat, lon, 0.0, -200.0 + i * 15)
                engine.update(Fix(y, x, speed / 3.6, 0.0)).proximity?.alarm
            }
        }
        assertEquals(listOf(false, false), alarms(55.0, 61.0))
        // Oscilar em torno do limite não troca o som; chegar ao limite, sim.
        assertEquals(listOf(true, true, true, false, false, true), alarms(80.0, 63.0, 61.0, 60.4, 61.0, 63.0))
        assertEquals(listOf<Boolean?>(false), alarms(80.0, limit = null))
        assertEquals(listOf<Boolean?>(false), alarms(80.0, type = AlertType.TRAFFIC_LIGHT_CAMERA))
    }

    @Test
    fun `bipes progressivos substituem o bipe de chegada`() {
        val events = engine(point(), config = AlertConfig(progressiveBeeps = true)).drive(lat, lon, 0.0, 55.0)
        assertEquals(1, events.size)
    }

    @Test
    fun `segundo aviso pode ser desligado`() {
        val engine = engine(point(), config = AlertConfig(overspeedWarning = false, arrivalBeep = false))
        assertEquals(1, engine.drive(lat, lon, 0.0, 90.0).size)
    }

    @Test
    fun `ignora ponto atras e em rua paralela`() {
        assertTrue(engine(point()).drive(lat, lon, 0.0, 60.0, from = 20.0, to = 900.0).isEmpty())
        assertTrue(engine(point(right = 120.0)).drive(lat, lon, 0.0, 60.0).isEmpty())
    }

    @Test
    fun `ignora tipo desligado`() {
        val config = AlertConfig(enabledTypes = setOf(AlertType.TOLL))
        assertTrue(engine(point(), config = config).drive(lat, lon, 0.0, 60.0).isEmpty())
    }

    @Test
    fun `une pontos colados do mesmo grupo`() {
        val engine = engine(point(), point(forward = 25.0, type = AlertType.TRAFFIC_LIGHT_SPEED))
        assertEquals(1, engine.drive(lat, lon, 0.0, 60.0).size)
    }

    @Test
    fun `fila de pontos proximos nao fica muda`() {
        val engine = engine(point(), point(forward = 60.0), point(forward = 120.0))
        assertEquals(3, engine.drive(lat, lon, 0.0, 60.0).size)
    }

    @Test
    fun `segundo da sequencia ganha aviso curto depois de passar o primeiro`() {
        for (type in listOf(AlertType.FIXED_CAMERA, AlertType.SPEED_BUMP)) {
            val events = engine(point(type = type, limit = null), point(forward = 60.0, type = type, limit = null))
                .drive(lat, lon, 0.0, 50.0)
            assertEquals("$type", 2, events.size)
            assertTrue(events[1] is AlertEvent.Another)
            assertTrue("${events[1].distance}", events[1].distance in 40.0..60.0)
        }
        // Cabines lado a lado são uma praça só.
        val toll = AlertType.TOLL
        assertEquals(1, engine(point(type = toll), point(forward = 60.0, type = toll)).drive(lat, lon, 0.0, 50.0).size)
    }

    @Test
    fun `radar da pista contraria nao ganha aviso curto, mas bipa`() {
        val other = point(forward = 60.0, right = -25.0)
        assertEquals(1, engine(point(), other).drive(lat, lon, 0.0, 50.0).size)
        val after = beeps(50.0, point(), other).filter { (at, _) -> at in 1.0..45.0 }
        assertTrue(after.isNotEmpty() && after.all { (_, proximity) -> proximity != null })
    }

    @Test
    fun `cada lugar da sequencia ganha um aviso curto por vez`() {
        fun texts(vararg gaps: Double) =
            engine(point(), *gaps.map { point(forward = it) }.toTypedArray()).drive(lat, lon, 0.0, 50.0).drop(1)
        // Um ponto por faixa ou por base: um aviso só.
        assertEquals(1, texts(50.0, 55.0, 60.0).size)
        val queue = texts(35.0, 75.0)
        assertEquals(2, queue.size)
        assertTrue(queue.all { it is AlertEvent.Another && it.distance < 45 })
    }

    @Test
    fun `aviso curto manda reduzir uma vez so`() {
        val events = engine(point(), point(forward = 60.0)).drive(lat, lon, 0.0, 90.0)
        assertEquals(3, events.size)
        assertTrue(events[1] is AlertEvent.SlowDown)
        assertTrue((events[2] as AlertEvent.Another).overLimit)
    }

    /** Etapa e sirene a cada posição, do metro -300 ao 100. */
    private fun beeps(kmh: Double, vararg points: AlertPoint): List<Pair<Double, Proximity?>> {
        val engine = engine(*points, config = AlertConfig(progressiveBeeps = true))
        return generateSequence(-300.0) { it + kmh / 3.6 }.takeWhile { it < 100 }.map {
            val (y, x) = move(lat, lon, 0.0, it)
            it to engine.update(Fix(y, x, kmh / 3.6, 0.0)).proximity
        }.toList()
    }

    @Test
    fun `bipes seguem ate o ultimo radar da sequencia`() {
        for (gap in listOf(10.0, 25.0, 45.0, 75.0)) {
            for (kmh in listOf(50.0, 90.0)) {
                val near = beeps(kmh, point(), point(forward = gap)).filter { (at, _) -> at in -100.0..gap - 1 }
                assertTrue("$gap m a $kmh km/h", near.all { (_, proximity) -> proximity?.alarm == (kmh > 60) })
                val after = beeps(kmh, point(), point(forward = gap)).filter { (at, _) -> at > gap + 1 }
                assertTrue("$gap m a $kmh km/h", after.all { (_, proximity) -> proximity == null })
            }
        }
    }

    @Test
    fun `sirene usa o menor limite entre radares colados`() {
        val near = beeps(50.0, point(limit = 60), point(forward = 10.0, limit = 40)).filter { (at, _) -> at in -100.0..9.0 }
        assertTrue(near.all { (_, proximity) -> proximity?.alarm == true })
    }

    @Test
    fun `nao esconde um limite menor nem outro grupo`() {
        val engine = engine(
            point(limit = 60),
            point(forward = 30.0, limit = 40),
            point(forward = 10.0, type = AlertType.SPEED_BUMP, limit = null),
        )
        val approaching = engine.drive(lat, lon, 0.0, 40.0).filterIsInstance<AlertEvent.Approaching>()
        assertEquals(3, approaching.size)
    }

    @Test
    fun `radar sem limite avisa com a mesma antecedencia e sem reduza`() {
        val known = engine(point(limit = 110)).drive(lat, lon, 0.0, 90.0)
        val unknown = engine(point(limit = null)).drive(lat, lon, 0.0, 90.0)
        assertEquals(known.single().distance, unknown.single().distance, 0.1)
        assertNull(unknown.single().point.speedLimit)
    }

    @Test
    fun `radar sem limite bipa com a mesma antecedencia, sem sirene`() {
        fun start(limit: Int?) = beeps(90.0, point(limit = limit)).first { (_, proximity) -> proximity != null }
        assertEquals(start(60).first, start(null).first, 0.1)
        assertEquals(Proximity(start(60).second!!.stage, alarm = false, unknownLimit = true), start(null).second)
        assertFalse(start(60).second!!.unknownLimit)
    }

    @Test
    fun `radar sem limite nao esconde o limite do vizinho`() {
        // No mesmo lugar, uma fala só, com o limite conhecido; a ordem não importa.
        for (gap in listOf(-20.0, 20.0)) {
            val events = engine(point(limit = null), point(forward = gap, limit = 60)).drive(lat, lon, 0.0, 90.0)
            val first = events.first() as AlertEvent.Approaching
            assertEquals("$gap", 60, first.point.speedLimit)
            assertTrue("$gap", first.overLimit)
            assertEquals("$gap", 1, events.count { it is AlertEvent.Approaching })
            assertEquals("$gap", 1, events.count { it is AlertEvent.SlowDown })
        }
        // Mais longe um do outro, o de limite conhecido ganha a própria fala.
        val apart = engine(point(limit = null), point(forward = 60.0, limit = 60)).drive(lat, lon, 0.0, 90.0)
        val spoken = apart.filterIsInstance<AlertEvent.Approaching>().map { it.point.speedLimit }
        assertEquals(listOf(null, 60), spoken)
        assertEquals(60, apart.filterIsInstance<AlertEvent.SlowDown>().single().point.speedLimit)
    }

    /** Expressa, central e local, como na Marginal Tietê: um radar e um limite para cada pista. */
    private fun parallelRoads() = arrayOf(
        point(limit = 90),
        point(forward = 20.0, right = 22.0, limit = 70),
        point(forward = 25.0, right = 45.0, limit = 60),
    )

    @Test
    fun `pistas paralelas dao uma fala com o limite de cada uma`() {
        val events = engine(*parallelRoads()).drive(lat, lon, 0.0, 90.0)
        assertEquals("quem está na expressa a 90 não pode ouvir Reduza", 1, events.size)
        val warning = events.single() as AlertEvent.Approaching
        assertEquals(listOf(90, 70, 60), warning.lanes)
        val phrase = Phrases.of(warning.copy(distance = 400.0))
        assertEquals("Radar fixo a 400 metros. Limite 90, 70 ou 60, conforme a pista.", phrase)
    }

    @Test
    fun `reduza usa o limite da pista em que o carro esta`() {
        for ((right, limit) in listOf(0.0 to 90, 22.0 to 70, 45.0 to 60)) {
            val (y, x) = move(lat, lon, 0.0, 0.0, right)
            val events = engine(*parallelRoads()).drive(y, x, 0.0, limit + 15.0)
            val slowDown = events.filterIsInstance<AlertEvent.SlowDown>()
            assertEquals("pista de $limit", listOf(limit), slowDown.map { it.point.speedLimit }.distinct())
        }
    }

    @Test
    fun `sirene ignora o radar da pista ao lado`() {
        val near = beeps(88.0, *parallelRoads()).filter { (at, _) -> at in -200.0..-1.0 }
        assertTrue(near.isNotEmpty() && near.all { (_, proximity) -> proximity?.alarm == false })
        val after = beeps(88.0, *parallelRoads()).filter { (at, _) -> at > 1 }
        assertTrue(after.all { (_, proximity) -> proximity?.alarm != true })
    }

    @Test
    fun `de longe sirene e tela seguem a fala com o limite de cada pista`() {
        // A base traz primeiro o radar da local: o limite dele não pode valer para quem está na expressa.
        val slow = point(right = 45.0, limit = 60)
        val roads = arrayOf(point(forward = 25.0, limit = 90), point(forward = 20.0, right = 22.0, limit = 70), slow)
        val config = AlertConfig(progressiveBeeps = true)
        fun far(kmh: Double): List<EngineResult> {
            val engine = engine(*roads, config = config)
            return generateSequence(-600.0) { it + kmh / 3.6 }.takeWhile { it < -310 }.map {
                val (y, x) = move(lat, lon, 0.0, it)
                engine.update(Fix(y, x, kmh / 3.6, 0.0))
            }.toList()
        }
        val inside = far(88.0)
        assertTrue(inside.any { it.proximity != null })
        assertTrue(inside.all { it.overLimit == null && it.proximity?.alarm != true })
        assertEquals(listOf(listOf(90, 70, 60)), inside.map { it.ahead.single().lanes }.distinct())
        // Acima do maior limite, é excesso em qualquer pista.
        val fast = far(105.0).last()
        assertEquals(90, fast.overLimit?.speedLimit)
        assertEquals(fast.ahead.single(), fast.ahead.highlighted(fast.overLimit))
        assertEquals(true, far(105.0).last().proximity?.alarm)
    }

    @Test
    fun `em estrada avisa cedo o radar que fica depois da curva`() {
        // A 300 m do radar, a estrada ainda aponta para outro lado: ele aparece 100 m fora do rumo.
        val events = engine(point(right = 100.0, limit = 80)).drive(lat, lon, 0.0, 110.0, to = -250.0)
        assertEquals(1, events.size)
        assertTrue(engine(point(right = 100.0, limit = 80)).drive(lat, lon, 0.0, 80.0, to = -250.0).isEmpty())
    }

    @Test
    fun `avisa de novo na volta`() {
        val engine = engine(point())
        assertEquals(1, engine.drive(lat, lon, 0.0, 60.0, to = 300.0).size)
        assertEquals(1, engine.drive(lat, lon, 180.0, 60.0, from = -300.0, to = 300.0).size)
    }

    @Test
    fun `parado perto do ponto nao repete nem dispara`() {
        val engine = engine(point())
        val (y, x) = move(lat, lon, 0.0, -100.0)
        assertTrue(engine.update(Fix(y, x, 0.0, null)).events.isEmpty())
        assertEquals(1, engine.update(Fix(y, x, 10.0, 0.0)).events.size)
        repeat(600) { assertTrue(engine.update(Fix(y, x, 0.0, null)).events.isEmpty()) }
        assertTrue(engine.update(Fix(y, x, 10.0, 0.0)).events.isEmpty())
    }

    @Test
    fun `proximo alerta some depois de passar`() {
        val engine = engine(point())
        val before = move(lat, lon, 0.0, -100.0)
        val after = move(lat, lon, 0.0, 30.0)
        assertEquals(1, engine.update(Fix(before.first, before.second, 16.0, 0.0)).ahead.size)
        assertTrue(engine.update(Fix(after.first, after.second, 16.0, 0.0)).ahead.isEmpty())
    }

    @Test
    fun `mostra pontos distantes sem tocar o aviso`() {
        val engine = engine(
            point(), point(forward = 30.0), point(forward = 400.0, type = AlertType.SPEED_BUMP, limit = null),
            point(right = 500.0, type = AlertType.TOLL, limit = null),
        )
        val (y, x) = move(lat, lon, 0.0, -1500.0)
        val result = engine.update(Fix(y, x, 25.0, 0.0))
        assertTrue(result.events.isEmpty())
        assertNull(result.overLimit)
        assertEquals(listOf(1500.0, 1900.0), result.ahead.map { Math.round(it.distance).toDouble() })
        assertFalse(result.ahead.any { it.announced })
    }

    @Test
    fun `lombadas mais perto nao tiram da tela o radar avisado`() {
        val bumps = listOf(-240.0, -150.0, -60.0).map { point(forward = it, type = AlertType.SPEED_BUMP, limit = null) }
        val engine = engine(*bumps.toTypedArray(), point(), config = AlertConfig(progressiveBeeps = true))
        val (y, x) = move(lat, lon, 0.0, -505.0)
        val result = engine.update(Fix(y, x, 100 / 3.6, 0.0))
        assertEquals(point(), (result.events.single() as AlertEvent.Approaching).point)
        assertEquals(listOf(bumps[0], bumps[1], point()), result.ahead.map { it.point })
        assertEquals(60, result.overLimit?.speedLimit)
        assertEquals(point(), result.ahead.highlighted(result.overLimit)?.point)
        assertEquals(bumps[0], result.ahead.highlighted(null)?.point)
    }

    @Test
    fun `tela repete o limite que a voz acabou de dizer`() {
        val engine = engine(point(limit = 50), point(forward = 100.0, limit = 40))
        var said = 0
        generateSequence(-600.0) { it + 20 }.takeWhile { it < 0 }.forEach {
            val (y, x) = move(lat, lon, 0.0, it)
            val result = engine.update(Fix(y, x, 20.0, 0.0))
            result.events.filterIsInstance<AlertEvent.SlowDown>().lastOrNull()?.let { event ->
                said++
                assertEquals(event.point.speedLimit, result.overLimit?.speedLimit)
                assertEquals(event.point, result.ahead.highlighted(result.overLimit)?.point)
            }
        }
        assertEquals(2, said)
    }

    @Test
    fun `indica excesso so depois do aviso e enquanto durar`() {
        val engine = engine(point())
        fun at(meters: Double, kmh: Double) = move(lat, lon, 0.0, meters)
            .let { (y, x) -> engine.update(Fix(y, x, kmh / 3.6, 0.0)).overLimit }
        assertNull(at(-900.0, 90.0))
        assertEquals(60, at(-300.0, 90.0)?.speedLimit)
        assertNull(at(-200.0, 58.0))
        assertEquals(60, at(-100.0, 70.0)?.speedLimit)
        assertNull(at(30.0, 90.0))
    }

    @Test
    fun `descarta posicao imprecisa`() {
        val (y, x) = move(lat, lon, 0.0, -100.0)
        assertTrue(engine(point()).update(Fix(y, x, 16.0, 0.0, 300.0)).events.isEmpty())
    }

    @Test
    fun `diz por que nao sabe o que ha a frente`() {
        val engine = engine(point())
        fun at(accuracy: Double, bearing: Double?, mps: Double) =
            move(lat, lon, 0.0, -300.0).let { (y, x) -> engine.update(Fix(y, x, mps, bearing, accuracy)) }
        assertEquals(Blind.NO_HEADING, at(5.0, null, 0.0).blind)
        assertEquals(Blind.IMPRECISE, at(120.0, 0.0, 20.0).blind)
        val moving = at(5.0, 0.0, 20.0)
        assertEquals(null, moving.blind)
        assertEquals(1, moving.ahead.size)
        // Parado no semáforo, o rumo anterior continua valendo.
        assertEquals(null, at(5.0, null, 0.0).blind)
    }

    @Test
    fun `funciona na virada do norte`() {
        assertEquals(20.0, Geo.angleDifference(350.0, 10.0), 1e-9)
        assertEquals(20.0, Geo.angleDifference(10.0, 350.0), 1e-9)
        assertEquals(180.0, Geo.angleDifference(0.0, 180.0), 1e-9)
    }

    @Test
    fun `frases faladas`() {
        val p = point()
        assertEquals("Radar fixo a 250 metros. Limite 60.", Phrases.of(AlertEvent.Approaching(p, 262.0, false)))
        assertEquals("Radar fixo a 250 metros. Limite 60. Reduza.", Phrases.of(AlertEvent.Approaching(p, 262.0, true)))
        assertEquals("Reduza! Limite 60.", Phrases.of(AlertEvent.SlowDown(p, 90.0)))
        assertEquals("Outro radar à frente.", Phrases.of(AlertEvent.Another(p, 50.0, false)))
        assertEquals("Outro radar à frente. Reduza.", Phrases.of(AlertEvent.Another(p, 50.0, true)))
        val unknown = AlertEvent.Approaching(point(limit = null), 262.0, false)
        assertEquals("Radar fixo a 250 metros. Confira o limite na placa.", Phrases.of(unknown))
        assertEquals("Radar fixo à frente. Confira o limite na placa.", Phrases.late(unknown))
        val light = point(type = AlertType.TRAFFIC_LIGHT_CAMERA, limit = null)
        assertEquals("Semáforo com câmera a 250 metros.", Phrases.of(AlertEvent.Approaching(light, 262.0, false)))
        val bump = point(type = AlertType.SPEED_BUMP, limit = null)
        assertEquals("Outra lombada à frente.", Phrases.of(AlertEvent.Another(bump, 50.0, false)))
        assertEquals("Lombada a 80 metros.", Phrases.of(AlertEvent.Approaching(bump, 82.0, false)))
        assertEquals("Lombada logo à frente.", Phrases.of(AlertEvent.Approaching(bump, 20.0, false)))
        assertFalse(Phrases.of(AlertEvent.Approaching(bump, 20.0, false)).orEmpty().contains("Limite"))
    }
}
