package com.fariq.dualcam.record

// Jenis kegagalan yang punya pesan sendiri; teks exception hanya untuk log

class MicrophoneFailure(detail: String) : Exception(detail)

class StorageWriteFailure(cause: Throwable) : Exception(cause)

class EncoderRejected(cause: Throwable) : Exception(cause)
