package com.yap.text

import android.util.Log

class StablePrefixEngine {
    private var lastComposingWords = listOf<String>()
    private var stabilityCounts = mutableMapOf<Int, Int>()
    private var committedPrefix = ""
    
    private val STABILITY_THRESHOLD = 3

    interface Callback {
        fun onCommit(text: String)
        fun onCompose(text: String)
    }

    fun reset() {
        lastComposingWords = emptyList()
        stabilityCounts.clear()
        committedPrefix = ""
    }

    fun getCommittedPrefix(): String = committedPrefix

    fun getUncommittedSuffix(): String = lastComposingWords.joinToString(" ")

    fun processUpdate(rawText: String, callback: Callback) {
        val newWords = rawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        
        if (newWords.isEmpty()) {
            callback.onCompose("")
            return
        }

        var commonPrefixIndex = 0
        while (commonPrefixIndex < newWords.size && 
               commonPrefixIndex < lastComposingWords.size && 
               newWords[commonPrefixIndex] == lastComposingWords[commonPrefixIndex]) {
            commonPrefixIndex++
        }

        for (i in 0 until commonPrefixIndex) {
            stabilityCounts[i] = (stabilityCounts[i] ?: 0) + 1
        }
        
        val maxWords = Math.max(newWords.size, lastComposingWords.size)
        for (i in commonPrefixIndex until maxWords) {
            stabilityCounts.remove(i)
        }

        var commitCount = 0
        while (commitCount < newWords.size && (stabilityCounts[commitCount] ?: 0) >= STABILITY_THRESHOLD) {
            commitCount++
        }

        if (commitCount > 0) {
            val wordsToCommit = newWords.subList(0, commitCount)
            val commitString = wordsToCommit.joinToString(" ") + " "
            committedPrefix += commitString
            callback.onCommit(commitString)
            
            val remainingWords = newWords.subList(commitCount, newWords.size)
            val nextStability = mutableMapOf<Int, Int>()
            for (i in commitCount until newWords.size) {
                nextStability[i - commitCount] = stabilityCounts[i] ?: 0
            }
            
            lastComposingWords = remainingWords
            stabilityCounts = nextStability
            callback.onCompose(remainingWords.joinToString(" "))
        } else {
            lastComposingWords = newWords
            callback.onCompose(newWords.joinToString(" "))
        }
    }
}
