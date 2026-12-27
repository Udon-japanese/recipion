package app.recipion.shared.text

// JS の toFixed と同じく、double の正確な値で四捨五入する（1.005 は "1.00"、1/128 は "0.007813"）。
internal expect fun toFixedString(value: Double, digits: Int): String
