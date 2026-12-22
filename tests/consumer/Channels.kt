package dev.ktpane.app

import androidx.compose.runtime.*
import dev.ktpane.sdk.*
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

// Independent lab sensors. The test harness supplies two deterministic channel sources.
@Composable fun App() {
    var output by remember { mutableStateOf("RUNNING") }
    LaunchedEffect(Unit) {
        var received = 0
        var errors = 0
        for (epoch in 0..99) {
            val pair = listOf("lab", "weather").mapIndexed { n, name ->
                val values = mutableListOf<Long>()
                val gaps = mutableListOf<Long>()
                val seq = PaneSubscription<Long>(name, epoch, n.toLong() - 1, { values.add(it) }, { gaps.add(it) }, 1)
                val stream = PaneHostStream(name, epoch, String::toLong, { index ->
                    seq.receive(name, epoch - 1, listOf(PaneDelta(index, -100L)))
                    seq.receive(name, epoch, listOf(PaneDelta(index, index)))
                    received++
                }, { errors++ })
                stream.open("listen_sensor", "stop_sensor", n.toString())
                Triple(stream, values, gaps)
            }
            delay(8)
            pair.forEachIndexed { index, (stream, values, gaps) ->
                stream.cancel()
                stream.cancel()
                check(values == (index..index + 3).map { it.toLong() })
                check(gaps == listOf(index + 1L, index + 3L))
            }
        }
        val bad = PaneHostStream("bad", 0, String::toInt, { error("unexpected") }, { errors++ })
        bad.open("listen_sensor", "stop_sensor")
        delay(150)
        check(received == 1200 && errors == 1 && !bad.active)
        output = "PASS · $received events · $errors rejection"
    }
    PaneTheme { PaneText(output) }
}
