package com.etelevizor.iptv.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.etelevizor.iptv.ETelevizorApp
import com.etelevizor.iptv.R
import com.etelevizor.iptv.data.CatchupUrlBuilder
import com.etelevizor.iptv.databinding.ActivitySearchBinding
import com.etelevizor.iptv.model.Channel
import com.etelevizor.iptv.model.EpgSearchHit
import com.etelevizor.iptv.player.PlayerActivity
import com.etelevizor.iptv.util.DeviceModeHelper
import com.etelevizor.iptv.util.ThemeHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Unified Search across BOTH Channels (Live/VOD/Series) AND Live/Archive/Upcoming TV Programs (EPG).
 */
class SearchActivity : BaseActivity() {

    private lateinit var binding: ActivitySearchBinding
    private val app get() = ETelevizorApp.instance
    private val prefs get() = app.prefs

    private var allChannels: List<Channel> = emptyList()
    private var activeTab: Int = 0 // 0 = All, 1 = Channels, 2 = EPG Programs
    private var searchJob: Job? = null

    private sealed class SearchRow {
        data class Header(val title: String) : SearchRow()
        data class ChannelItem(val channel: Channel) : SearchRow()
        data class ProgramItem(val hit: EpgSearchHit) : SearchRow()
    }

    private lateinit var adapter: CombinedSearchAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DeviceModeHelper.applyOrientation(this, prefs, isPlayer = false)
        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val theme = prefs.appTheme
        binding.searchRoot.setBackgroundColor(theme.bgColor)
        binding.searchHeader.setBackgroundColor(theme.surfaceColor)

        adapter = CombinedSearchAdapter(
            onChannelClick = { ch ->
                val list = allChannels.filter { it.group == ch.group }.ifEmpty { listOf(ch) }
                val idx = list.indexOfFirst { it.id == ch.id }.coerceAtLeast(0)
                startActivity(PlayerActivity.createChannelListIntent(this, list, idx))
            },
            onProgramClick = { hit ->
                val now = System.currentTimeMillis()
                val ch = hit.channel
                val prog = hit.program
                when {
                    prog.isLive(now) -> {
                        val list = allChannels.filter { it.group == ch.group }.ifEmpty { listOf(ch) }
                        val idx = list.indexOfFirst { it.id == ch.id }.coerceAtLeast(0)
                        startActivity(PlayerActivity.createChannelListIntent(this, list, idx))
                    }
                    prog.isPast(now) && app.repository.channelHasArchive(ch) -> {
                        val pl = app.repository.getPlaylistById(ch.playlistId)
                        val url = CatchupUrlBuilder.buildCatchupUrl(ch, prog, pl, prefs.globalCatchupType)
                        startActivity(PlayerActivity.createArchiveIntent(this, ch, url, prog.title))
                    }
                    prog.isPast(now) -> {
                        Toast.makeText(this, "Передача в архиве, но архив не включён на канале", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        Toast.makeText(
                            this,
                            "Начнётся в ${DeviceModeHelper.formatTime(prog.startTimeMs)} на «${ch.name}»",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )

        binding.rvSearchResults.layoutManager = LinearLayoutManager(this)
        binding.rvSearchResults.adapter = adapter

        binding.btnSearchBack.setOnClickListener { finish() }
        binding.btnSearchClear.setOnClickListener {
            binding.etGlobalSearch.setText("")
            binding.etGlobalSearch.requestFocus()
        }

        binding.btnTabSearchAll.setOnClickListener { setTab(0) }
        binding.btnTabSearchChannels.setOnClickListener { setTab(1) }
        binding.btnTabSearchEpg.setOnClickListener { setTab(2) }

        binding.etGlobalSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                triggerSearch(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        lifecycleScope.launch {
            allChannels = app.repository.loadAllChannels()
        }

        binding.etGlobalSearch.requestFocus()
    }

    private fun setTab(tab: Int) {
        activeTab = tab
        val accent = prefs.appTheme.accentColor
        val normal = getColor(R.color.text_primary)
        binding.btnTabSearchAll.setTextColor(if (tab == 0) accent else normal)
        binding.btnTabSearchChannels.setTextColor(if (tab == 1) accent else normal)
        binding.btnTabSearchEpg.setTextColor(if (tab == 2) accent else normal)
        triggerSearch(binding.etGlobalSearch.text.toString())
    }

    private fun triggerSearch(rawQuery: String) {
        searchJob?.cancel()
        val q = rawQuery.trim()
        if (q.length < 2) {
            adapter.submit(emptyList())
            binding.tvSearchStatus.text = "Введите минимум 2 символа для поиска по каналам и телепрограмме (эфиру)"
            return
        }
        searchJob = lifecycleScope.launch {
            delay(220)
            val qLow = q.lowercase()
            val matchedChannels = if (activeTab == 0 || activeTab == 1) {
                allChannels.filter {
                    it.name.lowercase().contains(qLow) ||
                        it.group.lowercase().contains(qLow) ||
                        it.number.toString() == qLow
                }.take(80)
            } else emptyList()

            val matchedPrograms = if (activeTab == 0 || activeTab == 2) {
                app.repository.searchEpgWithChannels(q)
            } else emptyList()

            val rows = mutableListOf<SearchRow>()
            if (matchedChannels.isNotEmpty()) {
                rows.add(SearchRow.Header("КАНАЛЫ И ФИЛЬМЫ (${matchedChannels.size})"))
                matchedChannels.forEach { rows.add(SearchRow.ChannelItem(it)) }
            }
            if (matchedPrograms.isNotEmpty()) {
                rows.add(SearchRow.Header("В ЭФИРЕ И ПЕРЕДАЧАХ EPG (${matchedPrograms.size})"))
                matchedPrograms.forEach { rows.add(SearchRow.ProgramItem(it)) }
            }

            adapter.submit(rows)
            binding.tvSearchStatus.text = if (rows.isEmpty()) {
                "По запросу «$q» ничего не найдено (для поиска по эфиру убедитесь, что загружен EPG)"
            } else {
                "Найдено: каналов ${matchedChannels.size} • передач в EPG ${matchedPrograms.size}"
            }
        }
    }

    private inner class CombinedSearchAdapter(
        private val onChannelClick: (Channel) -> Unit,
        private val onProgramClick: (EpgSearchHit) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var items: List<SearchRow> = emptyList()

        fun submit(list: List<SearchRow>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int = when (items[position]) {
            is SearchRow.Header -> 0
            is SearchRow.ChannelItem -> 1
            is SearchRow.ProgramItem -> 2
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inf = LayoutInflater.from(parent.context)
            return when (viewType) {
                0 -> HeaderVH(TextView(parent.context).apply {
                    textSize = 13f
                    setTextColor(prefs.appTheme.accentColor)
                    setPadding(12, 20, 12, 10)
                })
                1 -> ChannelVH(inf.inflate(R.layout.item_channel_list, parent, false))
                else -> ProgramVH(inf.inflate(R.layout.item_epg_search_hit, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val theme = prefs.appTheme
            when (val row = items[position]) {
                is SearchRow.Header -> (holder as HeaderVH).tv.text = row.title
                is SearchRow.ChannelItem -> {
                    val h = holder as ChannelVH
                    val ch = row.channel
                    h.itemView.background = ThemeHelper.createFocusTileDrawable(h.itemView.context, theme, 8f)
                    h.tvNumber.text = ch.number.toString()
                    h.tvNumber.setTextColor(theme.accentColor)
                    h.tvName.text = ch.name
                    val nowNext = app.repository.getNowNextCached(ch)
                    h.tvEpg.text = nowNext.current?.title ?: ch.group
                    if (ch.logoUrl.isNotBlank()) {
                        Glide.with(h.ivLogo).load(ch.logoUrl).override(128, 128).dontAnimate().placeholder(R.drawable.ic_channel_placeholder).into(h.ivLogo)
                    } else {
                        h.ivLogo.setImageResource(R.drawable.ic_channel_placeholder)
                    }
                    h.itemView.setOnClickListener { onChannelClick(ch) }
                }
                is SearchRow.ProgramItem -> {
                    val h = holder as ProgramVH
                    val hit = row.hit
                    val now = System.currentTimeMillis()
                    h.itemView.background = ThemeHelper.createFocusTileDrawable(h.itemView.context, theme, 8f)
                    h.tvChannel.text = "${hit.channel.number}. ${hit.channel.name}"
                    h.tvChannel.setTextColor(theme.accentColor)
                    h.tvTitle.text = hit.program.title
                    h.tvTime.text = "${DeviceModeHelper.formatDateTime(hit.program.startTimeMs)}–${DeviceModeHelper.formatTime(hit.program.endTimeMs)}"
                    if (hit.program.description.isNotBlank()) {
                        h.tvDesc.visibility = View.VISIBLE
                        h.tvDesc.text = hit.program.description
                    } else {
                        h.tvDesc.visibility = View.GONE
                    }
                    when {
                        hit.program.isLive(now) -> {
                            h.tvBadge.text = "● В ЭФИРЕ"
                            h.tvBadge.setBackgroundResource(R.drawable.bg_badge_green)
                        }
                        hit.program.isPast(now) -> {
                            h.tvBadge.text = "↺ АРХИВ"
                            h.tvBadge.setBackgroundResource(R.drawable.bg_badge_orange)
                        }
                        else -> {
                            h.tvBadge.text = "СКОРО"
                            h.tvBadge.setBackgroundResource(R.drawable.bg_badge_neutral)
                        }
                    }
                    if (hit.channel.logoUrl.isNotBlank()) {
                        Glide.with(h.ivLogo).load(hit.channel.logoUrl).override(128, 128).dontAnimate().placeholder(R.drawable.ic_channel_placeholder).into(h.ivLogo)
                    } else {
                        h.ivLogo.setImageResource(R.drawable.ic_channel_placeholder)
                    }
                    h.itemView.setOnClickListener { onProgramClick(hit) }
                }
            }
        }

        inner class HeaderVH(val tv: TextView) : RecyclerView.ViewHolder(tv)

        inner class ChannelVH(v: View) : RecyclerView.ViewHolder(v) {
            val tvNumber: TextView = v.findViewById(R.id.tvChannelNumber)
            val ivLogo: ImageView = v.findViewById(R.id.ivChannelLogo)
            val tvName: TextView = v.findViewById(R.id.tvChannelName)
            val tvEpg: TextView = v.findViewById(R.id.tvChannelEpg)
        }

        inner class ProgramVH(v: View) : RecyclerView.ViewHolder(v) {
            val ivLogo: ImageView = v.findViewById(R.id.ivHitLogo)
            val tvBadge: TextView = v.findViewById(R.id.tvHitBadge)
            val tvChannel: TextView = v.findViewById(R.id.tvHitChannel)
            val tvTime: TextView = v.findViewById(R.id.tvHitTime)
            val tvTitle: TextView = v.findViewById(R.id.tvHitProgramTitle)
            val tvDesc: TextView = v.findViewById(R.id.tvHitDesc)
        }
    }
}
