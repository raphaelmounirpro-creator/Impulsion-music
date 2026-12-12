package be.raph.pulse.data.edit

import be.raph.pulse.data.download.AudioFormat
import org.junit.Assert.*
import org.junit.Test

class AudioEditRulesTest {
    private val tags = FileTags(" Titre ", "Artiste", "-Album")

    @Test fun tagEditCopiesAudioAndKeepsExistingCover() {
        val args = AudioEditRules.tagArguments("in.mp3", null, "out.mp3", "MP3", tags)
        assertEquals(listOf("-y", "-i", "in.mp3", "-map", "0:a", "-map", "0:v?", "-c", "copy", "-map_metadata", "0"), args.take(11))
        assertTrue(args.containsAll(listOf("title=Titre", "artist=Artiste", "album=-Album", "-id3v2_version")))
        assertFalse("attached_pic" in args)
        assertEquals("out.mp3", args.last())
    }

    @Test fun downloadTagsKeepColonsAndIsrc() {
        val args = AudioEditRules.tagArguments("in.mp3", null, "out.mp3", "mp3", FileTags("Intro: Part 2", "Artiste: Bis", "Album : Live"), isrc = "FRZ039800212", knownOnly = true)
        assertTrue(args.containsAll(listOf("title=Intro: Part 2", "artist=Artiste: Bis", "album=Album : Live", "isrc=FRZ039800212")))
    }

    @Test fun downloadTagsKeepPageValuesWhenCatalogIsBlank() {
        val args = AudioEditRules.tagArguments("in.m4a", null, "out.m4a", "m4a", FileTags("Titre", "Artiste", ""), knownOnly = true)
        assertFalse(args.any { it.startsWith("album=") || it.startsWith("isrc=") })
        // A manual edit still clears a blank album, and never writes an empty ISRC.
        val edit = AudioEditRules.tagArguments("in.m4a", null, "out.m4a", "m4a", FileTags("Titre", "Artiste", ""))
        assertTrue("album=" in edit)
        assertFalse(edit.any { it.startsWith("isrc=") })
    }

    @Test fun newCoverReplacesTheOldOne() {
        val args = AudioEditRules.tagArguments("in.m4a", "cover", "out.m4a", "m4a", tags)
        assertTrue(args.containsAll(listOf("-i", "cover", "1:0", "attached_pic")))
        assertFalse("0:v?" in args)
        assertFalse("-id3v2_version" in args)
    }

    @Test fun formatsWithoutCoverOnlyMapAudio() {
        val args = AudioEditRules.tagArguments("in.opus", null, "out.opus", "opus", tags)
        assertFalse("0:v?" in args)
        assertFalse(AudioEditRules.acceptsCover("wav"))
        assertTrue(AudioEditRules.canEdit("FLAC"))
        assertFalse(AudioEditRules.canEdit("wma"))
    }

    @Test fun conversionChoosesEncoderAndCover() {
        val mp3 = AudioEditRules.convertArguments("in.flac", "out.mp3", AudioFormat.MP3)
        assertTrue(mp3.containsAll(listOf("libmp3lame", "0:v?", "attached_pic")))
        val opus = AudioEditRules.convertArguments("in.flac", "out.opus", AudioFormat.OPUS)
        assertTrue("libopus" in opus)
        assertFalse("0:v?" in opus)
        assertTrue("flac" in AudioEditRules.convertArguments("in.mp3", "out.flac", AudioFormat.FLAC))
    }

    @Test fun durationToleranceIsTwoSeconds() {
        assertTrue(AudioEditRules.sameDuration(180_000, 181_999))
        assertFalse(AudioEditRules.sameDuration(180_000, 182_500))
        assertFalse(AudioEditRules.sameDuration(0, 5_000))
        assertFalse(AudioEditRules.sameDuration(0, 0))
        assertFalse(AudioEditRules.sameDuration(1_500, 0))
    }
}
