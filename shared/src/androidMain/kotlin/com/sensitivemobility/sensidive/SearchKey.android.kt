package com.sensitivemobility.sensidive

import java.text.Normalizer

internal actual fun nfkd(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKD)

internal actual fun nfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)
