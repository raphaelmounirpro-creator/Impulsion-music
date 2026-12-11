package be.raph.pulse.core.model

import org.junit.Assert.*
import org.junit.Test

class SearchAndAudioTest {
    @Test fun accentsAndLigaturesAreNormalized() { assertEquals("ecole coeur aether strasse", SearchText.normalize("École Cœur Æther Straße")) }
    @Test fun queryDoesNotInjectFullTextOperators() { assertEquals("\"ecole*\" \"or*\" \"rock*\"",SearchText.query("École OR \"rock\"*")) }
    @Test fun punctuationOnlyFallsBackToLiteralSearch() { assertEquals("",SearchText.query("%_!")) }
    @Test fun queryIsBounded() { assertEquals(12, SearchText.query((1..100).joinToString(" ")).split(" ").size) }
    @Test fun deviceBandsAreLabelledReadably() {
        assertEquals(listOf("60 Hz","230 Hz","1 kHz","3,6 kHz","14 kHz"),listOf(60,230,1000,3600,14000).map(EqualizerBands::frequencyLabel))
        assertEquals(listOf("+6 dB","0 dB","−3 dB"),listOf(600,0,-300).map(EqualizerBands::levelLabel))
    }
}
