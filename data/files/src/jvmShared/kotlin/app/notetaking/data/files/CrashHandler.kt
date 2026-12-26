package app.notetaking.data.files

import app.notetaking.application.errors.ErrorCenter

/**
 * Catches everything that nothing else caught. On a background thread the app keeps running and shows the pop-up.
 * On [mainThread] the app cannot continue: the error is written to disk and shown at the next start (ERR-4).
 */
fun ErrorCenter.catchEverything(mainThread: Thread?) {
    val system = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        if (thread === mainThread || error is VirtualMachineError) {
            crash(error, "thread ${thread.name}")
            system?.uncaughtException(thread, error)
        } else {
            report(error, "Something in the background failed.", "thread ${thread.name}")
        }
    }
}
