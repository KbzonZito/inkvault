package dev.martinvergara.pizarra.launch

import dev.martinvergara.pizarra.MainActivity

/**
 * Opened by the system's note-taking shortcut (Android 14+ notes role), even from the lock screen.
 * Shows only a new drawing: never the gallery, so nothing private is visible while locked.
 */
class QuickNoteActivity : MainActivity() {
    override val quickNote = true
}
