package com.nuvio.tv.core.setup

/** What a new TV still needs, in the order it is offered. */
enum class FirstRunStep { PHONE, SERVICE, ADDON, TV, PLAY }

enum class FirstRunMark { OPEN, DONE, SKIPPED }

/** [RUNNING] opens by itself at the next start; [LATER] waits on Home; [OVER] is never shown again. */
enum class FirstRunStatus { RUNNING, LATER, OVER }

/** What is kept between starts. [done] holds the steps that were opened and leave no full trace of their own. */
data class FirstRunProgress(
    val status: FirstRunStatus,
    val done: Set<FirstRunStep> = emptySet(),
    val skipped: Set<FirstRunStep> = emptySet()
)

/** What the app itself can tell. */
data class FirstRunFacts(val service: Boolean = false, val addon: Boolean = false, val played: Boolean = false)

data class FirstRunState(val progress: FirstRunProgress, val facts: FirstRunFacts) {
    val marks: Map<FirstRunStep, FirstRunMark> = FirstRunStep.entries.associateWith { step ->
        val opened = step in progress.done
        val done = when (step) {
            // Having looked at the code is nothing yet; one thing brought over by the phone is.
            FirstRunStep.PHONE -> (facts.service && facts.addon) || (opened && (facts.service || facts.addon))
            FirstRunStep.SERVICE -> facts.service
            FirstRunStep.ADDON -> facts.addon
            FirstRunStep.TV -> opened
            FirstRunStep.PLAY -> facts.played
        }
        when {
            done -> FirstRunMark.DONE
            step in progress.skipped -> FirstRunMark.SKIPPED
            else -> FirstRunMark.OPEN
        }
    }

    /** The first step nobody has done or skipped, or null at the end. */
    val next: FirstRunStep? = FirstRunStep.entries.firstOrNull { marks[it] == FirstRunMark.OPEN }

    /** What the bar on Home names. The phone is only a way to do the others, and playing is what comes after. */
    val left: List<FirstRunStep> = listOf(FirstRunStep.SERVICE, FirstRunStep.ADDON, FirstRunStep.TV).filter { marks[it] != FirstRunMark.DONE }

    /** Home keeps the list until something can actually be played. */
    val waitsOnHome: Boolean = progress.status == FirstRunStatus.LATER && !facts.addon
}
