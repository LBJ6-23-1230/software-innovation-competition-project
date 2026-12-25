package cn.songyixia.mobile

import cn.songyixia.mobile.data.ReviewDatabase
import cn.songyixia.sync.BreakSummary
import cn.songyixia.sync.SummaryListener

class ReviewService : SummaryListener() {
    override fun save(summary: BreakSummary) = ReviewDatabase.get(this).reviews().accept(summary)
}
