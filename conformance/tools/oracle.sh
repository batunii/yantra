#!/bin/bash
# Runs Android's own code, the Kotlin in app/, to write the fixtures the Swift suite checks
# against. No Android SDK needed: what is compiled depends only on java.time and
# kotlinx.serialization.
#
#   conformance/tools/oracle.sh fixtures          # rewrite every fixture this oracle owns
#   conformance/tools/oracle.sh roundtrip IN OUT  # re-encode every IN/*.md into OUT/ with Kotlin
#
# Toolchain (see conformance/README.md for where each came from):
#   JDK 17                       $JAVA_HOME, else ~/.local/jdk-17*, else `java` on PATH
#   Kotlin 2.2.21                $KOTLINC_HOME, else ~/.local/kotlinc-2.2.21/kotlinc,
#                                else the jars in the Gradle cache
#   kotlinx.serialization 1.8.1  $KOTLIN_LIBS, else ~/.local/kotlin-libs-1.8.1, else the Gradle cache
#
# Whole files are compiled as they are. Where a rule sits inside a file that needs Android or Room
# (in progress and done, the focus line, a label's word), the declaration is cut out of the real
# source at run time, never retyped, so a change on Android shows up here or fails to compile.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
SRC="$REPO/app/src/main/java/ie/shoonya/yantra/data"
C=~/.gradle/caches/modules-2/files-2.1
jar() { find "$C/$1" -name "*.jar" ! -name "*sources*" 2>/dev/null | head -1; }

if [ -z "${JAVA_HOME:-}" ]; then
  for d in ~/.local/jdk-17*/jdk-17*; do [ -x "$d/bin/java" ] && export JAVA_HOME="$d"; done
fi
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
KOTLINC_HOME="${KOTLINC_HOME:-$HOME/.local/kotlinc-2.2.21/kotlinc}"
LIBS="${KOTLIN_LIBS:-$HOME/.local/kotlin-libs-1.8.1}"
ser() { if [ -f "$LIBS/$1-1.8.1.jar" ]; then echo "$LIBS/$1-1.8.1.jar"; else jar "org.jetbrains.kotlinx/$1/1.8.1"; fi; }
SERIALIZATION="$(ser kotlinx-serialization-json-jvm):$(ser kotlinx-serialization-core-jvm)"

OUT="$(mktemp -d "${TMPDIR:-/tmp}/yantra-oracle.XXXXXX")"
trap 'rm -rf "$OUT"' EXIT
GEN="$OUT/gen"
mkdir -p "$GEN" "$OUT/classes"

# `cut FILE FIRST LAST`: the lines from the first match of FIRST to the next match of LAST. Fails if
# there is nothing to cut, so a renamed declaration is an error and not an empty fixture.
cut_out() {
  local out
  out="$(awk -v first="$2" -v last="$3" '$0 ~ first {on=1} on {print} on && $0 ~ last {exit}' "$1")"
  [ -n "$out" ] || { echo "oracle: nothing matches /$2/ in $1" >&2; exit 1; }
  printf '%s\n' "$out"
}

# The entities and the reconciler's own store are compiled whole: Room's annotations come off the
# first, and the two classes the store takes from Repos.kt are cut out of it.
python3 -I "$HERE/strip-room.py" "$SRC/db/Entities.kt" "$GEN/Db.kt"

{ echo "package ie.shoonya.yantra.data.repo"
  echo "import kotlinx.serialization.Serializable"
  grep -E -B1 '^data class Select(Option|Config)[(]' "$SRC/repo/Repos.kt" | grep -v '^--$'
} > "$GEN/Select.kt"

# The store's two logging calls, which only say something when it refuses a write.
printf 'package ie.shoonya.yantra\nobject Trace { fun error(tag: String, message: String) {} }\n' > "$GEN/Trace.kt"
printf 'package android.util\nobject Log { fun w(tag: String, message: String) {} }\n' > "$GEN/Log.kt"

{ echo "package ie.shoonya.yantra.data.label"
  echo "import ie.shoonya.yantra.data.filter.Field"
  echo "import ie.shoonya.yantra.data.workspace.WorkspaceReconciler"
  echo "object LabelCanon {"
  cut_out "$SRC/label/LabelCanon.kt" '^    fun wordFor[(]' 'joinToString[(]"-"[)]'
  grep -E '^    fun key[(]name: String[)]' "$SRC/label/LabelCanon.kt"
  cut_out "$SRC/label/LabelCanon.kt" '^    fun sameTag[(]' '^    }'
  grep -A1 -E '^    fun namesTag[(]' "$SRC/label/LabelCanon.kt"
  echo "}"
} > "$GEN/Canon.kt"

# The palette without `nearest`, the one thing in it that needs android.graphics.
sed '/^    fun nearest(/,/^    }/d' "$SRC/label/LabelPalette.kt" > "$GEN/Palette.kt"
grep -q 'fun freshFor(' "$GEN/Palette.kt" && ! grep -q 'android[.]graphics' "$GEN/Palette.kt" \
  || { echo "oracle: LabelPalette.kt is no longer shaped as it was" >&2; exit 1; }

# The task order without the store that keeps the choice in Android's preferences.
sed -e '/^class TaskOrderStore(/,$d' -e '/^import android[.]/d' -e '/^import kotlinx[.]coroutines[.]/d' \
  "$SRC/filter/TaskOrder.kt" > "$GEN/TaskOrder.kt"

{ echo "package oracle.cut"
  echo "import ie.shoonya.yantra.data.db.*"
  echo "import ie.shoonya.yantra.data.format.*"
  echo "import ie.shoonya.yantra.data.workspace.FocusLog"
  echo "private fun editTask(t: TaskRef, transform: (TaskRef) -> TaskRef) = transform(t)"
  # NodeRepository.setInProgress and setDone, the change each makes to the task line.
  echo "fun setInProgress(id: TaskRef, inProgress: Boolean, me: String?): TaskRef ="
  cut_out "$SRC/repo/Repos.kt" 'writer[.]editTask[(]id[)] [{] t ->' '^        [}]$' | sed 's/writer[.]editTask/editTask/'
  echo "fun setDone(id: TaskRef, done: Boolean, today: java.time.LocalDate): TaskRef ="
  cut_out "$SRC/repo/Repos.kt" 'suspend fun setDone[(]id: String, done: Boolean[)]' '^    [}]$' \
    | sed -e 's/.*suspend fun setDone.*/    editTask(id) {/' -e 's/java[.]time[.]LocalDate[.]now[(][)]/today/'
  # WorkspaceReconciler.sessionLine
  cut_out "$SRC/workspace/WorkspaceReconciler.kt" '^    fun sessionLine[(]' 'joinToString[(]"\\\\t"[)][.]trimEnd'
  # WorkspaceReconciler.readSessions, over lines handed in instead of a store's files.
  echo "class LogFiles(private val lines: List<String>) { fun migrateLegacyFocusDir() {}; fun readFocus() = lines }"
  cut_out "$SRC/workspace/WorkspaceReconciler.kt" '^    private fun readSessions[(]' '^        [.]let [{] FocusLog[.]collapse' \
    | sed -e 's/private fun/fun/' -e 's/store: WorkspaceStore,/store: LogFiles,/'
  # The cross-device lock: whose a session is (FocusRepository.isMine) and what closing one records
  # (the rule inside FocusRepository.endSession).
  echo "private fun myLogins() = setOf(\"sai\", \"Sai-Work\")"
  cut_out "$SRC/repo/FocusRepository.kt" '^    fun isMine[(]' '^    }'
  echo "fun settled(actualSecs: Int, outcome: String): String {"
  cut_out "$SRC/repo/FocusRepository.kt" 'val settled =$' 'else outcome$'
  echo "return settled }"
  # The indent rule every structural write ends with.
  cut_out "$SRC/workspace/WorkspaceWriter.kt" '^    private fun withIndent[(]' '^    }' | sed 's/private fun/fun/'
  cut_out "$SRC/workspace/WorkspaceWriter.kt" '^    private fun normalized[(]' '^    }' | sed 's/private fun/fun/'
  # What a selection's Copy puts on the clipboard.
  cut_out "$SRC/workspace/WorkspaceWriter.kt" '^    private fun forClipboard[(]' '^    }' | sed 's/private fun/fun/'
} > "$GEN/Cut.kt"

# What a row's context is made of: the reader, and `metaContext`, out of a Compose file. The chip it
# reads is cut down to the two fields it asks of one.
ROW="$SRC/../ui/components/RowContext.kt"
{ echo "package oracle.row"
  echo "import ie.shoonya.yantra.data.db.BuiltIns"
  echo "import ie.shoonya.yantra.data.filter.*"
  echo "import ie.shoonya.yantra.data.label.LabelCanon"
  echo "import ie.shoonya.yantra.ui.format.RowMetaContext"
  echo "data class ChipData(val defId: String, val isLabel: Boolean)"
  echo "object Credentials { const val ACCOUNT = \"account\" }"
  cut_out "$ROW" '^data class Expected[(]' '^}'
  grep -E '^data class RowContext[(]' "$ROW"
  cut_out "$ROW" '^fun RowContext[.]metaContext[(]' '^[)]$'
} > "$GEN/Row.kt"

# The week Home: its model is compiled whole, the day's items and the rail's task cut out of files
# that need Room.
CAL="$SRC/../ui/calendar"
{ echo "package ie.shoonya.yantra.ui.calendar"
  echo "import java.time.LocalDate"
  echo "import java.time.LocalDateTime"
  cut_out "$CAL/CalendarModel.kt" '^sealed interface DayItem' '^}'
  grep -E '^typealias CalendarDays' "$CAL/CalendarModel.kt"
} > "$GEN/Day.kt"
{ echo "package ie.shoonya.yantra.data.db"
  cut_out "$SRC/db/Daos.kt" '^data class RailTask[(]' '^[)]$'
} > "$GEN/Rail.kt"

# Search: compiled whole, and the two rows it reads with Room's column names taken off.
{ echo "package ie.shoonya.yantra.data.db"
  for name in SearchNode SearchTag; do cut_out "$SRC/db/SearchDao.kt" "^data class $name[(]" '^[)]$'; done
} | sed -E 's/@ColumnInfo[(]name = "[a-z_]+"[)] //' > "$GEN/SearchRows.kt"

# Stats: the data, the grouping and the words are cut out of the screen, and `build` itself out of its
# view model, over a container cut down to the five things it asks of one.
STATS="$SRC/../ui/focus/StatsScreen.kt"
{ echo "package oracle.stats"
  echo "import ie.shoonya.yantra.data.db.*"
  echo "import ie.shoonya.yantra.data.format.Links"
  echo "import ie.shoonya.yantra.ui.format.Durations"
  echo "import java.time.*"
  cut_out "$STATS" '^data class DayStat[(]' 'todayCount = stats[.]todayCount,'
  echo ")"
  grep -E '^private fun plural[(]' "$STATS" | sed 's/private //'
  cut_out "$STATS" '^private fun personOf[(]' 'else s[.]by[.]lowercase[(][)]'
  cut_out "$STATS" '^private fun rollup[(]' '^        [.]take[(]8[)]'
  echo "class Workspace(val id: String, val name: String)"
  echo "class Nodes(private val held: Map<String, NodeEntity>) {"
  echo "  fun byId(id: String) = held[id]"
  cut_out "$SRC/repo/Repos.kt" 'suspend fun ancestors[(]id: String[)]' '^    [}]$' | sed -e 's/suspend //' -e 's/dao[.]byId/byId/g'
  echo "}"
  echo "class Focus { fun isMine(s: FocusSessionEntity) = oracle.cut.isMine(s) }"
  echo "class Container(val nodes: Nodes, private val open: List<Workspace>, val today: LocalDate, val zone: ZoneId) {"
  echo "  val focus = Focus()"
  echo "  fun openWorkspaces() = open"
  echo "  fun workspaceNames() = open.takeIf { it.size >= 2 }.orEmpty().associate { it.id to it.name }"
  echo "}"
  echo "class Model(private val container: Container) {"
  cut_out "$STATS" 'private suspend fun build[(]sessions' '^    }$' \
    | sed -e 's/private suspend fun/fun/' -e 's/ZoneId[.]systemDefault[(][)]/container.zone/' -e 's/LocalDate[.]now[(][)]/container.today/'
  echo "}"
  echo "fun heroWords(span: Span, stats: Stats, review: WeekReview): List<String> {"
  cut_out "$STATS" '^    val b = stats[.]breakdown[(]span[)]$' '^    }$'
  echo "return lines }"
  echo "fun figure(secs: Int): List<String> {"
  cut_out "$STATS" '^    val text = when [{]$' '^    }$'
  cut_out "$STATS" '^    val spoken = if' 'else Durations[.]spoken'
  echo "return listOf(text, spoken) }"
  echo "fun note(row: GroupStat, isTask: Boolean): String {"
  cut_out "$STATS" 'val note = buildString [{]$' '^                                    }$'
  echo "return note }"
  echo "fun opening(stats: Stats): Span { val spanPick: Span? = null"
  grep -E '^    val span = spanPick' "$STATS"
  echo "return span }"
  echo "fun cutsOffered(stats: Stats): List<Cut> {"
  grep -E '^    val cutsOffered = ' "$STATS"
  echo "return cutsOffered }"
} > "$GEN/Stats.kt"

# Notifications: the planner is compiled whole; the words are cut out of the receiver that says them.
REM="$SRC/../reminders"
{ echo "package ie.shoonya.yantra.data.db"
  cut_out "$SRC/db/Daos.kt" '^data class ReminderRow[(]' '^[}]$'
} > "$GEN/ReminderRow.kt"
RECEIVER="$REM/ReminderReceiver.kt"
{ echo "package oracle.notify"
  echo "import ie.shoonya.yantra.data.db.*"
  echo "import ie.shoonya.yantra.data.format.Links"
  echo "import ie.shoonya.yantra.reminders.NotificationPlanner"
  echo "import ie.shoonya.yantra.ui.format.Clock"
  cut_out "$RECEIVER" '^    private fun leadTime[(]' '^    }' | sed 's/private fun/fun/'
  cut_out "$RECEIVER" '^    private fun eventWhen[(]' '^    }' | sed 's/private fun/fun/'
  # title, text, tag, what opens and what there is to focus on: `fire`, from the state it has read.
  echo "fun reminderWords(node: NodeEntity, event: EventEntity?, forTask: NodeEntity?, offsetMin: Int, nodeId: String): List<String?> {"
  cut_out "$RECEIVER" '^        val isEvent = event != null$' '^            else -> if [(]offsetMin <= 0[)] "It is time"'
  echo "        }"
  # Which actions it carries, by the same tests the builder makes.
  echo '        val actions = listOf(if (focusTask != null) "Start focus" else "Open", "Snooze ${NotificationPlanner.SNOOZE_MIN} min") +'
  echo '            (if (!isEvent || forTask != null) listOf("Done") else emptyList())'
  echo "return listOf(title, text, tag, opens, focusTask, actions.joinToString(\",\")) }"
  grep -F 'ifBlank { "A task" }' "$RECEIVER" | sed -e 's/.*[.]setContentTitle[(]/fun deadlineTitle(node: NodeEntity) = /' -e 's/[)]$//'
  grep -F '"Deadline tomorrow"' "$RECEIVER" | sed -e 's/.*[.]setContentText[(]/fun deadlineText(offsetMin: Int) = /' -e 's/[)]$//'
  echo "fun summaryWords(summary: NotificationPlanner.DaySummary, is24: Boolean): List<String> {"
  cut_out "$RECEIVER" '^        fun line[(]p: NotificationPlanner[.]Planned[)]' 'if [(]summary[.]count > 3[)] " and [$][{]summary[.]count - 3[}] more" else ""$'
  echo 'return listOf(text) + summary.first.map { line(it) } }'
} > "$GEN/Notify.kt"

# The Today widget: its rules are compiled whole; the rows, what makes one of a task, and the sections are
# cut out of a Glance file.
LIST="$SRC/../widget/ListWidget.kt"
{ echo "package ie.shoonya.yantra.widget"
  echo "import ie.shoonya.yantra.data.db.*"
  echo "import ie.shoonya.yantra.data.format.Links"
  echo "import ie.shoonya.yantra.data.time.todayMidnight"
  echo "import ie.shoonya.yantra.ui.format.Dates"
  grep -E '^fun (dateLabel|dateTimeLabel|deadlineLabel)[(]epochMillis: Long[)]: String = ' "$SRC/../ui/components/Common.kt"
  grep -E '^private const val DAY_MS = ' "$LIST"
  cut_out "$LIST" '^data class WidgetRow[(]' '^[)]$'
  cut_out "$LIST" '^data class WidgetLabel[(]' '^[)]$'
  cut_out "$LIST" '^internal fun buildRows[(]' '^}'
  cut_out "$LIST" '^sealed interface WidgetItem' '^}'
  cut_out "$LIST" '^internal fun groupToday[(]' '^}'
} > "$GEN/Today.kt"

# The always-on focus view reads the timer's state, the one part of that file with no Android in it.
{ echo "package ie.shoonya.yantra.domain"; echo "class FocusTimer {"
  cut_out "$SRC/../domain/FocusTimer.kt" '^    data class State[(]' '^    }'
  echo "}"
} > "$GEN/Timer.kt"

# The day's hours: what a drag does to a block, what letting go and putting a task down write, and the
# tray's words. Cut out of the Compose files and the view model, over a writer that holds one page.
TL="$CAL/TimelineView.kt"
VM="$CAL/CalendarViewModel.kt"
TRAY="$CAL/TaskRail.kt"
WRITER="$SRC/workspace/WorkspaceWriter.kt"
{ echo "package oracle.timeline"
  echo "import ie.shoonya.yantra.data.db.RailTask"
  echo "import ie.shoonya.yantra.data.format.*"
  echo "import ie.shoonya.yantra.data.workspace.PageMapper"
  echo "import ie.shoonya.yantra.ui.calendar.*"
  echo "import java.time.ZoneId"
  grep -E '^private const val SNAP = ' "$TL"
  cut_out "$TL" '^enum class Grab [{]' '^}'
  cut_out "$TL" '^data class DragState[(]' '^[)]$'
  grep -E '^private fun snap[(]' "$TL"
  cut_out "$TL" '^private fun DragState[.]stretched[(]' '^}' | sed 's/private fun/fun/'
  cut_out "$TL" '^private fun DragState[.]snapped[(]' '^}' | sed 's/private fun/fun/'
  cut_out "$VM" '^private fun ie.shoonya.yantra.data.format.DueSpec.movedTo[(]' '^[)]$'
  echo "private const val PLACED = 0"
  echo "class Held<T>(var value: T)"
  echo "class CalendarModel(var page: PageDoc, private val zone: ZoneId) {"
  echo "  object viewModelScope { fun launch(body: () -> Unit) = body() }"
  echo "  private val _armed = Held<RailTask?>(null)"
  echo "  val container = this; val workspaces = this; val db = this; val nodes = this; val store = this"
  echo "  val device: String? = null"
  echo "  fun now() = 0L"
  echo "  fun eventDao() = this"
  echo "  fun inboxList() = page.id"
  echo "  fun writerFor(id: String) = this"
  # Every task here is on the one page, which is its list.
  echo "  private fun pageOf(taskId: String): String? = page.id"
  echo "  fun byId(id: String) = page.blocks.firstOrNull { it is EventRef && it.id == id }"
  echo "  private fun edit(id: String, transform: (Block) -> Block) {"
  echo "    page = page.copy(blocks = page.blocks.mapIndexed { i, b -> if (blockIdOf(b, page.id, page.blocks, i) == id) transform(b) else b }) }"
  echo "  fun editEvent(nodeId: String, change: Int, transform: (EventRef) -> EventRef) = edit(nodeId) { if (it is EventRef) transform(it) else it }"
  echo "  fun editTask(nodeId: String, change: Int, transform: (TaskRef) -> TaskRef) = edit(nodeId) { if (it is TaskRef) transform(it) else it }"
  echo "  fun writePage(next: PageDoc) { page = next }"
  echo "  private fun <T> locked(body: () -> T) = body()"
  echo "  private fun newId() = \"new\""
  echo "  private fun ensurePage(id: String) {}"
  echo "  private fun loadPage(id: String): PageDoc? = page"
  echo "  private fun refreshIndex(c: Int) {}"
  echo "  private fun onChange(c: Int) {}"
  cut_out "$WRITER" '^    suspend fun addEvent[(]' '^        }$' | sed -e 's/suspend fun/fun/' -e 's/Instant[.]of/java.time.Instant.of/' -e 's/Change[.]STRUCTURAL/PLACED/g'
  cut_out "$WRITER" '^    private fun indexOfBlock[(]' '^    }$'
  cut_out "$WRITER" '^    private fun blockIdOf[(]' '^        }$'
  cut_out "$VM" '^    fun createSitting[(]' '^    }$'
  cut_out "$VM" '^    fun spanTo[(]' '^    }$'
  echo "}"
  echo "fun chip(b: RailBucket, shelves: Map<RailBucket, List<RailTask>>, day: java.time.LocalDate, today: java.time.LocalDate): String {"
  grep -F 'val planningOther = RailBucket.DAY in shelves' "$TRAY"
  grep -F 'val first = b == RailBucket.TODAY' "$TRAY"
  grep -F 'val count = shelves[b].orEmpty().size + if (first)' "$TRAY"
  grep -F 'val name = if (first && planningOther)' "$TRAY" | sed 's/, day)/, day, today)/'
  grep -F 'label = if (count > 0)' "$TRAY" | sed -e 's/label = /return /' -e 's/,$//'
  echo "}"
  cut_out "$TRAY" '^private fun emptyWord[(]' '^}' | sed -e 's/private fun/fun/' -e 's/LocalDate[?][)]/LocalDate?, today: java.time.LocalDate)/' -e 's/shelfName(shelf, day)/shelfName(shelf, day, today)/'
  cut_out "$TRAY" '^internal fun shelfName[(]' '^}' | sed -e 's/internal fun/fun/' -e 's/LocalDate[?][)]/LocalDate?, today: java.time.LocalDate)/' -e '/val today = /d'
} > "$GEN/Timeline.kt"

SOURCES=(
  "$SRC/format/PageDoc.kt" "$SRC/format/PageCodec.kt" "$SRC/format/Links.kt" "$SRC/format/ImageEmbed.kt" "$SRC/format/BlockRuns.kt" "$SRC/format/Markdown.kt" "$SRC/format/PageText.kt"
  "$SRC/filter/Filter.kt" "$GEN/TaskOrder.kt" "$SRC/filter/RuleForm.kt" "$SRC/filter/RuleSets.kt" "$SRC/filter/RuleQuery.kt" "$HERE/Rules.kt" "$SRC/rank/Rank.kt" "$SRC/time/Days.kt" "$SRC/sync/ConflictResolver.kt" "$SRC/workspace/FocusLog.kt"
  "$SRC/label/LabelRegistry.kt" "$SRC/capture/CaptureParse.kt"
  "$SRC/filter/FilterCompiler.kt" "$SRC/db/BuiltIns.kt" "$SRC/workspace/WorkspaceStore.kt" "$SRC/workspace/WorkspaceReconciler.kt"
  "$SRC/workspace/PageMapper.kt" "$SRC/format/Reminders.kt" "$SRC/filter/Salience.kt" "$SRC/../ui/format/RowMeta.kt" "$SRC/../ui/format/Dates.kt" "$GEN/Row.kt" "$HERE/Rows.kt" "$GEN/Day.kt" "$GEN/Rail.kt" "$CAL/WeekModel.kt" "$CAL/RailBuckets.kt" "$CAL/TimelineLayout.kt" "$GEN/Timeline.kt" "$HERE/Timeline.kt" "$SRC/../ui/format/Durations.kt" "$HERE/Week.kt" "$GEN/SearchRows.kt" "$SRC/search/SearchText.kt" "$SRC/search/SearchCorpus.kt" "$SRC/search/SearchEngine.kt" "$SRC/search/SearchArchive.kt" "$HERE/Search.kt" "$GEN/Stats.kt" "$HERE/Stats.kt" "$GEN/ReminderRow.kt" "$REM/NotificationPlanner.kt" "$GEN/Notify.kt" "$HERE/Notify.kt" "$SRC/../ui/node/BlockMarkdown.kt" "$GEN/Palette.kt" "$SRC/../domain/FocusLock.kt"
  "$GEN/Db.kt" "$GEN/Select.kt" "$GEN/Trace.kt" "$GEN/Log.kt" "$GEN/Canon.kt" "$GEN/Cut.kt" "$HERE/Oracle.kt" "$HERE/Views.kt" "$HERE/Small.kt" "$GEN/Today.kt" "$GEN/Timer.kt" "$SRC/../domain/AmbientFrame.kt" "$SRC/../widget/TodayEvents.kt"
)

if [ -x "$KOTLINC_HOME/bin/kotlinc" ]; then
  "$KOTLINC_HOME/bin/kotlinc" -nowarn -cp "$SERIALIZATION" \
    -Xplugin="$KOTLINC_HOME/lib/kotlinx-serialization-compiler-plugin.jar" -d "$OUT/classes" "${SOURCES[@]}"
  RUNTIME="$KOTLINC_HOME/lib/kotlin-stdlib.jar:$SERIALIZATION"
else
  COMPILER="$(jar org.jetbrains.kotlin/kotlin-compiler-embeddable/2.2.21):$(jar org.jetbrains.kotlin/kotlin-stdlib/2.2.21):$(jar org.jetbrains.kotlin/kotlin-script-runtime/2.2.21):$(jar org.jetbrains.kotlin/kotlin-reflect/2.2.10):$(jar org.jetbrains.kotlin/kotlin-daemon-embeddable/2.2.21):$(jar org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.8.0):$(jar org.jetbrains/annotations/13.0)"
  RUNTIME="$(jar org.jetbrains.kotlin/kotlin-stdlib/2.2.21):$SERIALIZATION"
  "$JAVA" -Xmx2g -cp "$COMPILER" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn \
    -no-stdlib -no-reflect -cp "$RUNTIME" \
    -Xplugin="$(jar org.jetbrains.kotlin/kotlin-serialization-compiler-plugin-embeddable/2.2.21)" \
    -d "$OUT/classes" "${SOURCES[@]}"
fi
run() { "$JAVA" -Dfile.encoding=UTF-8 -cp "$OUT/classes:$RUNTIME" oracle.OracleKt "$@"; }

case "${1:-fixtures}" in
  fixtures)
    python3 -I "$HERE/make-sources.py"
    python3 -I "$HERE/make-pages.py"
    python3 -I "$HERE/make-filters.py"
    F="$REPO/conformance"
    mkdir -p "$F/meta" "$F/pages" "$F/focus" "$F/labels" "$F/rank"
    run lines "$HERE/lines-sources.json" "$F/pages/lines.json"
    run json "$F/meta/json.json"
    run roundtrip "$F/pages/roundtrip/in" "$F/pages/roundtrip/out"
    run status "$F/pages/status.json"
    run embeds "$F/pages/embeds.json"
    run merge "$F/pages/merge.json"
    run filters "$F/meta/filters.json"
    run filterfile "$HERE/filter-sources.json" "$F/meta/filters-random.json"
    run rules "$HERE/filter-sources.json" "$F/meta/rules-random.json" 1200
    run palette "$F/labels/palette.json"
    run log "$F/focus/log.json"
    run logmerge "$F/focus/merge-random.json" 200
    run pagemerge "$F/pages/merge-random.json" 200
    run words "$F/labels/words.json"
    run registry "$F/labels/registry.json" 200
    run ranks "$F/rank/positions.json"
    run lock "$F/focus/lock-random.json" 300
    mkdir -p "$F/capture"
    run typed "$F/capture/typed-random.json" 500
    run markers "$F/pages/markers.json" 600
    run runs "$F/pages/runs.json" 600
    run inline "$F/pages/inline.json" 1500
    run selection "$F/pages/selection.json" 600
    run rowmeta "$F/meta/rowmeta.json" 1500
    mkdir -p "$F/calendar"
    run week "$F/calendar/week-random.json" 300
    run timeline "$F/calendar/timeline-random.json" 600
    mkdir -p "$F/search"
    run search "$F/search/random.json" 150
    mkdir -p "$F/stats"
    run stats "$F/stats/random.json" 100
    mkdir -p "$F/notify"
    run notify "$F/notify/random.json" 200
    run labeldraft "$F/capture/label-draft.json" 1500
    run small absent "$F/meta/absent-random.json"
    run small today "$F/calendar/today-widget.json"
    run small ambient "$F/stats/ambient-random.json"
    run views "$OUT/views.json" 30 30
    python3 -I "$HERE/run-views.py" "$OUT/views.json" "$F/meta/views-random.json"
    ;;
  # views OUT [worlds] [rules each]: a bigger run of the same, for comparing the two apps.
  views) run views "$OUT/views.json" "${3:-300}" "${4:-100}"; python3 -I "$HERE/run-views.py" "$OUT/views.json" "$2" ;;
  roundtrip) run roundtrip "$2" "$3" ;;
  *) run "$@" ;;
esac
