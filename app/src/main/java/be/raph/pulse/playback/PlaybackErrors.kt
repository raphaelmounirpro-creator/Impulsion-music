package be.raph.pulse.playback

import androidx.media3.common.PlaybackException

/** User-facing explanation of a Media3 error code. Codes are grouped by family (2xxx I/O, 3xxx parsing, 4xxx decoding, 5xxx audio output). */
object PlaybackErrors {
    fun message(code: Int): String = when (code) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
            "Ce fichier est introuvable ou n’est plus autorisé. Actualisez la musique ou passez au titre suivant."
        in 3000..3999 -> "Ce fichier semble endommagé ou son format n’est pas reconnu."
        in 4000..4999 -> "Ce fichier ne peut pas être décodé sur cet appareil."
        in 5000..5999 -> "La sortie audio est indisponible. Vérifiez le casque ou l’appareil Bluetooth, puis réessayez."
        else -> "La lecture de ce titre a échoué."
    }
}
