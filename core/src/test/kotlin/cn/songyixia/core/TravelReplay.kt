package cn.songyixia.core

import java.io.File
import java.util.Locale
import kotlin.math.abs

/** JVM-only evaluation. One input file represents one dataset and one consented export. */
object TravelReplay {
    data class Row(val owner: String, val start: Long, val fixed: Int, val observation: Observation)
    data class Prediction(val row: Row, val estimate: Estimate) {
        val actual = row.observation.totalSec - row.observation.waitSec
    }

    fun parse(lines: List<String>): List<Row> {
        require(lines.firstOrNull() == "owner,version,from,to,startMs,referenceSec,totalSec,waitSec,valid")
        val token = Regex("[a-zA-Z0-9][a-zA-Z0-9_-]{0,39}")
        val rows = lines.drop(1).mapIndexed { i, line ->
            val cells = line.split(',')
            require(cells.size == 9 && cells.take(4).all { token.matches(it) } && cells[2] != cells[3]) {
                "Invalid identifiers or field count at line ${i + 2}"
            }
            val start = cells[4].toLong()
            val fixed = cells[5].toInt()
            val total = cells[6].toInt()
            val wait = cells[7].toInt()
            val valid = cells[8].toBooleanStrict()
            require(start >= 0 && fixed in 1..86400 && total > 0 && wait in 0 until total)
            val leg = Leg(cells[1], cells[2], cells[3])
            val observation = Observation(leg, BudgetPolicy.net(start, total), total, wait, valid)
            require(!valid || observation.usable())
            Row(cells[0], start, fixed, observation)
        }
        require(rows.distinctBy { Triple(it.owner, it.observation.leg, it.start) }.size == rows.size) {
            "Duplicate owner, leg and start time"
        }
        require(rows.groupBy { it.observation.leg }.values.all { group -> group.map { it.fixed }.distinct().size == 1 }) {
            "Reference changed without a new route version"
        }
        return rows
    }

    fun replay(rows: List<Row>): List<Prediction> = rows.filter { it.observation.usable() }
        .groupBy { it.owner to it.observation.leg }.values.flatMap { group ->
            val past = mutableListOf<Observation>()
            group.sortedBy { it.start }.map { row ->
                // The estimator also rejects prior departures still in progress at this start.
                val model = TravelEstimator.estimate(row.observation.leg, row.fixed, row.start, past)
                past += row.observation
                Prediction(row, model)
            }
        }.sortedWith(compareBy({ it.row.owner }, { it.row.observation.leg.version },
            { it.row.observation.leg.from }, { it.row.observation.leg.to }, { it.row.start }))

    fun summary(predictions: List<Prediction>): String = buildString {
        require(predictions.isNotEmpty()) { "No comparable observations" }
        appendLine("owner,version,from,to,count,cold,fixedMAE,personalMAE,fixedUnder,personalUnder," +
            "fixedMaxUnderSec,personalMaxUnderSec")
        fun line(key: String, group: List<Prediction>) {
            val fixed = group.map { it.row.fixed - it.actual }
            val personal = group.map { it.estimate.seconds - it.actual }
            fun mae(errors: List<Int>) = String.format(Locale.ROOT, "%.2f", errors.map { abs(it) }.average())
            // Signed errors are prediction minus net travel time. Overestimates contribute zero.
            fun maxUnder(errors: List<Int>) = errors.maxOf { (-it).coerceAtLeast(0) }
            appendLine(listOf(key, group.size, group.count { it.estimate.samples == 0 },
                mae(fixed), mae(personal), fixed.count { it < 0 }, personal.count { it < 0 },
                maxUnder(fixed), maxUnder(personal)).joinToString(","))
        }
        predictions.groupBy {
            val leg = it.row.observation.leg
            listOf(it.row.owner, leg.version, leg.from, leg.to).joinToString(",")
        }.forEach { (key, group) -> line(key, group) }
        line("ALL,,,", predictions)
    }

    @JvmStatic fun main(args: Array<String>) {
        val rows = parse(File(args[0]).readLines())
        val predictions = replay(rows)
        val summary = summary(predictions)
        val directory = File(args[1]).apply { mkdirs() }
        directory.resolve("summary.csv").writeText(summary)
        directory.resolve("predictions.csv").printWriter().use { out ->
            out.println("owner,version,from,to,startMs,samples,p80,fixedSec,personalSec,actualSec")
            predictions.forEach { p ->
                val leg = p.row.observation.leg
                out.println(listOf(p.row.owner, leg.version, leg.from, leg.to, p.row.start,
                    p.estimate.samples, p.estimate.p80 ?: "", p.row.fixed, p.estimate.seconds, p.actual)
                    .joinToString(","))
            }
        }
        println("Dataset=${directory.name}, excluded=${rows.size - predictions.size}")
        println(summary.lines().first())
        println(summary.trim().lines().last())
    }
}
