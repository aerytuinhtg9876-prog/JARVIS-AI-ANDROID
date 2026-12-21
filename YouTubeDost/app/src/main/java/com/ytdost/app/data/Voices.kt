package com.ytdost.app.data

data class VoiceOption(val id: String, val label: String)

val VOICES = listOf(
    VoiceOption("Puck", "Puck — जोशीला, यारों वाला"),
    VoiceOption("Achird", "Achird — दोस्ताना, नरम"),
    VoiceOption("Zubenelgenubi", "Zubenelgenubi — बेफ़िक्र, कैज़ुअल"),
    VoiceOption("Umbriel", "Umbriel — आराम वाला, ठंडा"),
    VoiceOption("Charon", "Charon — समझदार, साफ़"),
    VoiceOption("Fenrir", "Fenrir — जोश वाला"),
    VoiceOption("Orus", "Orus — पक्का, दमदार"),
    VoiceOption("Algieba", "Algieba — मुलायम, स्मूद"),
    VoiceOption("Iapetus", "Iapetus — साफ़, सीधा"),
    VoiceOption("Enceladus", "Enceladus — धीमा, हल्की साँस वाला")
)
