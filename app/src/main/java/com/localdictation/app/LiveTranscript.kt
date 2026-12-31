package com.localdictation.app

/** The speculative open sentence is replaceable; only committed words become final. */
internal class LiveTranscript(private val language: String, private val punctuation: PunctuationMode) {
    private val committed = mutableListOf<List<TimedWord>>()
    private var partial = emptyList<TimedWord>()

    fun commit(words: List<TimedWord>) {
        if (words.isNotEmpty()) committed.add(words.toList())
        partial = emptyList()
    }
    fun replace(words: List<TimedWord>) {
        committed.clear()
        commit(words)
    }
    fun partial(open: List<TimedWord>, tail: List<TimedWord>) {
        partial = open + tail
    }
    fun preview(): String = PunctuationFormatter.format(committed + listOf(partial), language, punctuation)
    fun finalText(): String = PunctuationFormatter.format(committed, language, punctuation)
}
