package io.paritytech.polkadotapp.tinyasr

/** Speech to text on the phone itself. Sound is mono, 16 kHz. Both calls are slow and throw when a model is unusable. */
object TinyAsrNative {
    init {
        System.loadLibrary("tinyasr_java")
    }

    /** The language spoken among [candidates], separated by commas. Empty when nobody speaks. */
    @JvmStatic
    external fun detect(lidPath: String, vadPath: String, candidates: String, pcm: ShortArray): String

    @JvmStatic
    external fun transcribe(asrPath: String, vadPath: String, lang: String, pcm: ShortArray): String
}
