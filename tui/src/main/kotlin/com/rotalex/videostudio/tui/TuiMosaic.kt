package com.rotalex.videostudio.tui

import androidx.compose.runtime.Composable
import com.jakewharton.mosaic.runMosaicMain
import com.jakewharton.mosaic.ui.Column
import com.jakewharton.mosaic.ui.Text

/** The Mosaic main screen: the shared snapshot lines, one per row. */
@Composable
fun TuiScreen(snapshot: TuiSnapshot) {
    Column {
        for (line in tuiLines(snapshot)) {
            Text(line)
        }
    }
}

/** Runs the Mosaic program against the current interactive terminal. */
fun runTuiMosaic(snapshot: TuiSnapshot) {
    runMosaicMain {
        TuiScreen(snapshot)
    }
}
