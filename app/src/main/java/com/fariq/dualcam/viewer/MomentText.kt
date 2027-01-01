package com.fariq.dualcam.viewer

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val INDONESIAN = Locale("id", "ID")
private val DATE_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", INDONESIAN)
private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH.mm", INDONESIAN)

fun formatCaptureDate(takenAt: LocalDateTime): String = DATE_FORMAT.format(takenAt)

fun formatCaptureTime(takenAt: LocalDateTime): String = TIME_FORMAT.format(takenAt)
