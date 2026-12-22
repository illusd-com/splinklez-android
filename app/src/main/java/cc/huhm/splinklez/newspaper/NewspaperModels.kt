package cc.huhm.splinklez.newspaper

data class PaperStory(
    val id: String,
    val title: String,
    val summary: String,
    val body: String,
    val source: String,
    val stamp: String,
    val category: String,
)

data class PaperIndex(
    val name: String,
    val close: Double,
    val change: Double,
    val pct: Double,
)

data class PaperStock(
    val code: String,
    val name: String,
    val close: Double,
    val change: Double,
    val pct: Double,
)

data class PaperWx(
    val city: String,
    val wx: String,
    val minT: Int?,
    val maxT: Int?,
    val pop: Int?,
)

data class PaperMarket(
    val date: String,
    val taiex: PaperIndex?,
    val indices: List<PaperIndex>,
    val stocks: List<PaperStock>,
)

data class NewspaperIssue(
    val city: String,
    val lead: PaperStory?,
    val related: PaperStory?,
    val extend: PaperStory?,
    val flashes: List<PaperStory>,
    val focus: List<PaperStory>,
    val shorts: List<PaperStory>,
    val market: PaperMarket?,
    val localWx: PaperWx?,
    val cities: List<PaperWx>,
    val weatherNote: String?,
)
