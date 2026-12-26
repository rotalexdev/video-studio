package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.engine.audio.WavAnalyzer
import com.rotalex.videostudio.core.engine.script.ScriptValidator
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BenchFixturesTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `fixtures plan the declared frame counts and tile coverage`() {
        assertEquals(150, BenchFixtures.fixture("W5").frames)
        assertEquals(450, BenchFixtures.fixture("W15").frames)
        assertEquals(1350, BenchFixtures.fixture("W45").frames)

        for (fixture in BenchFixtures.all()) {
            val beats = fixture.script.beats
            assertEquals(0.0, beats.first().tIn)
            assertEquals(fixture.durationS, beats.last().tOut)
            for (index in 1 until beats.size) {
                assertEquals(beats[index - 1].tOut, beats[index].tIn)
            }
            val coverage =
                ScriptValidator()
                    .validate(fixture.script)
                    .checks
                    .single { it.id == "cobertura" }
            assertTrue(coverage.ok, "${fixture.id}: ${coverage.detail}")
        }
    }

    @Test
    fun `fixture transitions land on chunk boundaries 60 120 240`() {
        val starts =
            BenchFixtures
                .fixture("W45")
                .script.beats
                .map { (it.tIn * BenchFixtures.FPS).toInt() }
        assertTrue(60 in starts, "no beat starts at frame 60: $starts")
        assertTrue(120 in starts, "no beat starts at frame 120: $starts")
        assertTrue(240 in starts, "no beat starts at frame 240: $starts")
    }

    @Test
    fun `fixture hash is stable per fixture and differs across fixtures`() {
        val first = BenchFixtures.hash(BenchFixtures.fixture("W15"))
        val second = BenchFixtures.hash(BenchFixtures.fixture("W15"))
        assertEquals(first, second)
        assertNotEquals(first, BenchFixtures.hash(BenchFixtures.fixture("W5")))
        assertFailsWith<IllegalArgumentException> { BenchFixtures.fixture("W99") }
    }

    @Test
    fun `exact wav carries the exact fixture duration`() {
        val path = temp.resolve("fixture.wav")
        BenchFixtures.writeExactWav(path, 15.0)

        assertEquals(15.0, WavAnalyzer().analyze(path).durationS)
        assertTrue(Files.size(path) > 44)
    }
}
