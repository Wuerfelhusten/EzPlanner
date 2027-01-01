package com.moddingforge.ezplanner.ui.screens.review

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.YearReview
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.components.shareImage
import com.moddingforge.ezplanner.ui.formatDate
import com.moddingforge.ezplanner.ui.i18n.displayTitle
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.monthName
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class Page(val top: Color, val bottom: Color) {
    INTRO(Color(0xFF3B2A8C), Color(0xFF120D33)),
    SPENT(Color(0xFF8C2A4B), Color(0xFF2A0D1A)),
    CATEGORIES(Color(0xFF0F5C6E), Color(0xFF071F2B)),
    HABITS(Color(0xFF7A4A12), Color(0xFF26160A)),
    MONTHS(Color(0xFF2A4F9C), Color(0xFF0C1836)),
    SAVED(Color(0xFF176B45), Color(0xFF08261A)),
    SUMMARY(Color(0xFF3B2A8C), Color(0xFF120D33)),
}

private val Faded = Color.White.copy(alpha = 0.75f)

/** The finished year page by page, like a story: tap or swipe. Calculated on the phone, nothing is sent anywhere. */
@Composable
fun YearReviewScreen(nav: NavController, year: Int) {
    val repo = LocalRepository.current
    val transactions by repo.transactions.collectAsStateWithLifecycle(null)
    val types by repo.expenseTypes.collectAsStateWithLifecycle(null)
    val categories by repo.categories.collectAsStateWithLifecycle(null)
    val pots by repo.pots.collectAsStateWithLifecycle(null)
    val settings by repo.settings.collectAsStateWithLifecycle(null)
    val fx = Fx.current
    val review = remember(transactions, types, categories, pots, settings?.budget, fx) {
        YearReview.of(
            year, transactions ?: return@remember null, types ?: return@remember null, categories ?: return@remember null,
            settings?.budget ?: return@remember null, fx, Ledger.debtIds(pots ?: return@remember null),
        )
    }

    // The pages are dark in every theme, so the status bar needs light icons here.
    val view = LocalView.current
    DisposableEffect(Unit) {
        val bars = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        val status = bars?.isAppearanceLightStatusBars
        val navigation = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            if (status != null) bars.isAppearanceLightStatusBars = status
            if (navigation != null) bars.isAppearanceLightNavigationBars = navigation
        }
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        if (review == null) {
            Box(Modifier.fillMaxSize().background(Page.INTRO.bottom))
        } else {
            ReviewPager(review, onClose = { nav.popBackStack() })
        }
    }
}

@Composable
private fun ReviewPager(r: YearReview, onClose: () -> Unit) {
    val pages = Page.entries.filter {
        when (it) {
            Page.CATEGORIES -> r.topCategories.isNotEmpty()
            Page.HABITS -> r.biggest != null
            Page.MONTHS -> r.priciestMonth != null
            Page.SAVED -> r.summary.savedNet > 0 || r.budgetMonths > 0
            else -> true
        }
    }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager) { i ->
            val page = pages[i]
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(page.top, page.bottom)))
                    .pointerInput(i) {
                        // Left third: back, everything else: on.
                        detectTapGestures { p ->
                            val target = if (p.x < size.width / 3) i - 1 else i + 1
                            if (target in pages.indices) scope.launch { pager.animateScrollToPage(target) }
                        }
                    }
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 64.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                val shown = pager.settledPage == i
                when (page) {
                    Page.INTRO -> Intro(r)
                    Page.SPENT -> Spent(r, shown)
                    Page.CATEGORIES -> Categories(r)
                    Page.HABITS -> Habits(r)
                    Page.MONTHS -> Months(r)
                    Page.SAVED -> Saved(r, shown)
                    Page.SUMMARY -> Summary(r)
                }
            }
        }
        Row(
            Modifier.statusBarsPadding().padding(start = 20.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            pages.indices.forEach { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .background(Color.White.copy(alpha = if (i <= pager.currentPage) 0.95f else 0.3f), RoundedCornerShape(2.dp)),
                )
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, stringResource(R.string.common_close)) }
        }
    }
}

@Composable
private fun Lead(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, color = Faded, modifier = Modifier.padding(bottom = 6.dp))

@Composable
private fun Big(text: String) =
    Text(text, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))

/** Counts up to [cents] once the page is [shown]. */
@Composable
private fun BigAmount(cents: Long, shown: Boolean) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(shown) { if (shown) progress.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    Big(Money.format(if (progress.value >= 1f) cents else (cents * progress.value.toDouble()).toLong()))
}

@Composable
private fun ColumnScope.Intro(r: YearReview) {
    Lead(stringResource(R.string.review_intro_lead))
    Big("${r.year}")
    val first = r.period.first.monthName()
    Body(
        when {
            r.period.isFullYear -> stringResource(R.string.review_intro_full)
            r.period.months == 1 -> stringResource(R.string.review_intro_one, first)
            else -> stringResource(R.string.review_intro_part, first, r.period.months)
        },
    )
    Text(stringResource(R.string.review_intro_hint), style = MaterialTheme.typography.bodyMedium, color = Faded, modifier = Modifier.padding(top = 40.dp))
}

@Composable
private fun ColumnScope.Spent(r: YearReview, shown: Boolean) {
    Lead(stringResource(R.string.review_spent_lead))
    BigAmount(r.summary.expensesTotal, shown)
    Body(pluralStringResource(R.plurals.review_spent_count, r.expenseCount, r.expenseCount))
    r.expensesPerMonth?.let { Body(stringResource(R.string.review_spent_average, Money.format(it))) }
    r.changePercent?.let {
        Body(
            when {
                it > 0 -> stringResource(R.string.review_more, it, r.year - 1)
                it < 0 -> stringResource(R.string.review_less, abs(it), r.year - 1)
                else -> stringResource(R.string.review_same, r.year - 1)
            },
        )
    }
}

@Composable
private fun ColumnScope.Categories(r: YearReview) {
    Lead(stringResource(R.string.review_categories_lead))
    Big(localized(r.topCategories.first().category?.name.orEmpty()))
    Spacer(Modifier.height(12.dp))
    CategoryBars(r, amounts = true)
}

@Composable
private fun CategoryBars(r: YearReview, amounts: Boolean, limit: Int = Int.MAX_VALUE) {
    val max = r.topCategories.first().cents
    r.topCategories.take(limit).forEach { c ->
        Column(Modifier.padding(vertical = 6.dp)) {
            Row {
                Text(localized(c.category?.name.orEmpty()), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                val percent = "${Math.round(c.cents * 100.0 / r.summary.expensesTotal)} %"
                Text(if (amounts) "${Money.format(c.cents)} · $percent" else percent, style = MaterialTheme.typography.titleMedium)
            }
            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.15f))) {
                Box(
                    Modifier
                        .fillMaxWidth((c.cents.toFloat() / max).coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .background(Color((c.category?.color ?: 0xFFFFFFFF).toInt()), RoundedCornerShape(4.dp)),
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.Habits(r: YearReview) {
    val big = r.biggest ?: return
    Lead(stringResource(R.string.review_biggest_lead))
    Big(Money.format(Fx.current.toBase(big)))
    Body(stringResource(R.string.review_biggest_text, big.displayTitle(), big.date.formatDate()))
    r.favorite?.let {
        Spacer(Modifier.height(36.dp))
        Lead(stringResource(R.string.review_favorite_lead))
        Text(localized(it.title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Body(pluralStringResource(R.plurals.review_favorite_text, it.count, it.count, Money.format(it.cents)))
    }
}

@Composable
private fun ColumnScope.Months(r: YearReview) {
    val top = r.priciestMonth ?: return
    Lead(stringResource(R.string.review_month_lead))
    Big(top.month.monthName())
    Body(stringResource(R.string.review_month_text, Money.format(top.cents)))
    r.cheapestMonth?.let { Body(stringResource(R.string.review_month_cheapest, it.month.monthName(), Money.format(it.cents))) }
    if (r.freeDays > 0) {
        Spacer(Modifier.height(36.dp))
        Lead(stringResource(R.string.review_free_lead))
        Text(pluralStringResource(R.plurals.review_free_days, r.freeDays, r.freeDays), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Body(stringResource(R.string.review_free_text, r.days))
    }
}

@Composable
private fun ColumnScope.Saved(r: YearReview, shown: Boolean) {
    if (r.summary.savedNet > 0) {
        Lead(stringResource(R.string.review_saved_lead))
        BigAmount(r.summary.savedNet, shown)
        r.savingsPercent?.let { Body(stringResource(R.string.review_saved_percent, it)) }
    }
    if (r.budgetMonths > 0) {
        if (r.summary.savedNet > 0) Spacer(Modifier.height(36.dp))
        Lead(stringResource(R.string.review_budget_lead))
        Text(
            stringResource(R.string.review_budget_kept, r.budgetKept, r.budgetMonths),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Card to share. Amounts are left out unless switched on: only shares and counts are shown. */
@Composable
private fun ColumnScope.Summary(r: YearReview) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    var amounts by rememberSaveable { mutableStateOf(false) }
    val period = if (r.period.isFullYear) "${r.year}" else periodLabel(r.period)
    Column(
        Modifier
            .fillMaxWidth()
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
            .background(Brush.linearGradient(listOf(Color(0xFF5B3FD1), Color(0xFF8C2A6B))), RoundedCornerShape(24.dp))
            .padding(22.dp),
    ) {
        Text(stringResource(R.string.review_title, period), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        if (amounts) {
            Fact(stringResource(R.string.analytics_expenses), Money.format(r.summary.expensesTotal))
            if (r.summary.savedNet > 0) Fact(stringResource(R.string.analytics_saved), Money.format(r.summary.savedNet))
        }
        r.savingsPercent?.let { Fact(stringResource(R.string.review_fact_rate), "$it %") }
        if (r.budgetMonths > 0) Fact(stringResource(R.string.review_fact_budget), "${r.budgetKept} / ${r.budgetMonths}")
        Fact(stringResource(R.string.review_fact_free), "${r.freeDays}")
        r.priciestMonth?.let { Fact(stringResource(R.string.review_month_lead), it.month.monthName()) }
        if (r.topCategories.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CategoryBars(r, amounts, limit = 3)
        }
        Text("EzPlanner", style = MaterialTheme.typography.labelMedium, color = Faded, modifier = Modifier.padding(top = 12.dp).align(Alignment.End))
    }
    Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.review_show_amounts), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = amounts, onCheckedChange = { amounts = it })
    }
    val title = stringResource(R.string.review_share)
    Button(
        onClick = { scope.launch { runCatching { shareImage(context, layer.toImageBitmap(), "EzPlanner-${r.year}.png", title) } } },
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1B1433)),
        modifier = Modifier.padding(top = 10.dp).fillMaxWidth().height(52.dp),
    ) {
        Icon(Icons.Default.Share, null, Modifier.padding(end = 8.dp))
        Text(title)
    }
}

@Composable
private fun Fact(label: String, value: String) = Row(Modifier.padding(vertical = 4.dp)) {
    Text(label, style = MaterialTheme.typography.bodyLarge, color = Faded, modifier = Modifier.weight(1f))
    Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}
