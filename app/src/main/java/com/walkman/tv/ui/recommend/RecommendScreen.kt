package com.walkman.tv.ui.recommend

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.walkman.tv.data.model.BoardInfo
import com.walkman.tv.data.model.SourceID
import com.walkman.tv.data.model.Track
import com.walkman.tv.ui.NavSection
import com.walkman.tv.ui.appContainer
import com.walkman.tv.ui.components.Artwork
import com.walkman.tv.ui.components.TvFocusable
import com.walkman.tv.ui.components.TvPill
import com.walkman.tv.ui.theme.AppColors
import kotlinx.coroutines.launch

/**
 * 推荐页 v3（参考酷我音乐车机版）：左侧大播放卡常驻 + 右侧内容纵向滚动
 * （三块快捷磁贴 / 为你推荐歌曲行 / 四平台榜单磁贴 / 推荐歌单）。
 * 顶部导航与搜索框在 RootScreen 的 TopNav；无全局底部播放条。
 */
@Composable
fun RecommendScreen(
  onNavigate: (NavSection) -> Unit,
  onOpenPlayer: () -> Unit,
  onOpenQueue: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val settings by appContainer.settingsStore.settings.collectAsState()
  val home by appContainer.homeStore.state.collectAsState()
  val scope = rememberCoroutineScope()
  var detail by remember { mutableStateOf<DetailView?>(null) }
  var loadingDetail by remember { mutableStateOf(false) }

  LaunchedEffect(settings.homeSources) {
    appContainer.homeStore.loadIfNeeded(settings.homeSources)
  }

  // 「为你推荐」歌曲行数据：首页状态里只有歌单/榜单列表、没有单曲，
  // 取第一个榜单（源顺序酷我优先）的歌曲当推荐行，点行整榜入队播放。
  val recommendBoard = home.boards.firstOrNull()
  var recommendTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
  var recommendBoardId by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(recommendBoard?.let { "${it.source.key}_${it.id}" }) {
    val board = recommendBoard ?: return@LaunchedEffect
    val key = "${board.source.key}_${board.id}"
    if (recommendBoardId == key) return@LaunchedEffect
    val svc = appContainer.boards.serviceFor(board.source)
    val tracks = runCatching { svc?.fetchTracks(board.bangid, 1) ?: emptyList() }
      .getOrDefault(emptyList())
    recommendTracks = tracks
    recommendBoardId = key
  }

  val activeLabel = home.sources.joinToString(" · ") { it.displayName }

  fun openSonglist(info: com.walkman.tv.data.model.SonglistInfo) {
    if (loadingDetail) return
    scope.launch {
      loadingDetail = true
      val svc = appContainer.songlists.serviceFor(info.source)
      val d = runCatching { svc?.fetchDetail(info) }.getOrNull()
      detail = DetailView(
        title = info.name,
        subtitle = info.author.takeIf { it.isNotBlank() } ?: info.source.displayName,
        tracks = d?.tracks ?: emptyList(),
      )
      loadingDetail = false
    }
  }

  fun openBoard(board: BoardInfo) {
    if (loadingDetail) return
    scope.launch {
      loadingDetail = true
      val svc = appContainer.boards.serviceFor(board.source)
      val tracks = runCatching { svc?.fetchTracks(board.bangid, 1) ?: emptyList() }.getOrDefault(emptyList())
      detail = DetailView(
        title = board.name,
        subtitle = board.source.displayName,
        tracks = tracks,
      )
      loadingDetail = false
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    Row(modifier = Modifier.fillMaxSize().padding(vertical = 14.dp)) {
      NowPlayingCard(onOpenPlayer = onOpenPlayer, onOpenQueue = onOpenQueue)
      Spacer(Modifier.width(18.dp))
      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxHeight().focusGroup(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        item { ShortcutTiles(onNavigate) }
        when {
          settings.homeSources.isEmpty() -> item { NoSourcesHint(onNavigate) }
          home.isLoading && home.recommendations.isEmpty() && home.boards.isEmpty() ->
            item { LoadingPlaceholder() }
          else -> {
            if (recommendTracks.isNotEmpty()) {
              item {
                SectionHeader(
                  "为你推荐",
                  recommendBoard?.let { "${it.source.displayName} · ${it.name}" },
                  trailing = null,
                ) {}
              }
              itemsIndexed(recommendTracks.take(4), key = { index, t -> "${index}_${t.id}" }) { index, track ->
                RecommendTrackRow(track) {
                  appContainer.playbackController.setQueue(recommendTracks, index, true)
                }
              }
            }
            val chartTiles = chartTilesFor(home.boards)
            if (chartTiles.isNotEmpty()) {
              item {
                SectionHeader("排行榜", activeLabel, trailing = "查看全部") {
                  onNavigate(NavSection.Leaderboard)
                }
              }
              item {
                ChartTiles(chartTiles) { board -> openBoard(board) }
              }
            }
            if (home.recommendations.isNotEmpty()) {
              item {
                SectionHeader("推荐歌单", activeLabel, trailing = "查看全部") {
                  onNavigate(NavSection.Songlist)
                }
              }
              item {
                SonglistRow(home.recommendations) { info -> openSonglist(info) }
              }
            }
          }
        }
      }
    }

    detail?.let { d ->
      com.walkman.tv.ui.components.TracksDetailOverlay(
        title = d.title,
        subtitle = d.subtitle,
        tracks = d.tracks,
        onBack = { detail = null },
        onOpenPlayer = onOpenPlayer,
      )
    }
  }
}

private data class DetailView(val title: String, val subtitle: String?, val tracks: List<Track>)

/**
 * 三块大快捷磁贴。点磁贴进对应页；点右下白色播放钮直接播放：
 * 我喜欢的 / 播放历史 用现有 libraryStore 数据 setQueue 播放（空则进我的列表），
 * 歌单广场没有可直接播放的队列，播放钮同磁贴切到歌单 tab。
 */
@Composable
private fun ShortcutTiles(onNavigate: (NavSection) -> Unit) {
  val love by appContainer.libraryStore.love.collectAsState()
  val history by appContainer.libraryStore.history.collectAsState()
  val controller = appContainer.playbackController
  Row(
    modifier = Modifier.fillMaxWidth().height(92.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    ShortcutTile(
      title = "我喜欢的",
      subtitle = if (love.tracks.isNotEmpty()) "${love.tracks.size} 首" else "收藏的歌曲",
      colors = listOf(Color(0xFFDE5460), Color(0xFFA82C42)),
      modifier = Modifier.weight(1f),
      onClick = { onNavigate(NavSection.Library) },
      onPlay = {
        if (love.tracks.isNotEmpty()) controller.setQueue(love.tracks, 0, true)
        else onNavigate(NavSection.Library)
      },
    )
    ShortcutTile(
      title = "播放历史",
      subtitle = if (history.tracks.isNotEmpty()) "${history.tracks.size} 首 · 最近播放" else "最近播放",
      colors = listOf(Color(0xFF5478DE), Color(0xFF344CA8)),
      modifier = Modifier.weight(1f),
      onClick = { onNavigate(NavSection.Library) },
      onPlay = {
        if (history.tracks.isNotEmpty()) controller.setQueue(history.tracks, 0, true)
        else onNavigate(NavSection.Library)
      },
    )
    ShortcutTile(
      title = "歌单广场",
      subtitle = "四平台歌单",
      colors = listOf(Color(0xFF2EA36B), Color(0xFF1D7A52)),
      modifier = Modifier.weight(1f),
      onClick = { onNavigate(NavSection.Songlist) },
      onPlay = { onNavigate(NavSection.Songlist) },
    )
  }
}

@Composable
private fun ShortcutTile(
  title: String,
  subtitle: String,
  colors: List<Color>,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
  onPlay: () -> Unit,
) {
  TvFocusable(
    onClick = onClick,
    shape = RoundedCornerShape(16.dp),
    container = Color.Transparent,
    focusedContainer = Color.Transparent,
    modifier = modifier.fillMaxHeight(),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .clip(RoundedCornerShape(16.dp))
        .background(Brush.linearGradient(colors)),
    ) {
      Column(
        modifier = Modifier
          .align(Alignment.CenterStart)
          .padding(start = 20.dp, end = 64.dp),
      ) {
        Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp))
        Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
      }
      // 右下白色圆形播放钮（嵌套可点，点按不触发磁贴本身）
      TvPill(
        onClick = onPlay,
        shape = CircleShape,
        containerColor = Color.White,
        contentPadding = PaddingValues(11.dp),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 14.dp),
      ) {
        Icon(
          Icons.Filled.PlayArrow,
          contentDescription = "播放$title",
          tint = Color(0xFF141A20),
          modifier = Modifier.size(24.dp),
        )
      }
    }
  }
}

/** 「为你推荐」歌曲行：小封面 + 歌名/歌手 + 右侧绿播放钮，整行点按播放。 */
@Composable
private fun RecommendTrackRow(track: Track, onPlay: () -> Unit) {
  TvFocusable(
    onClick = onPlay,
    shape = RoundedCornerShape(14.dp),
    container = Color.White.copy(alpha = 0.05f),
    focusedContainer = AppColors.CardElevated,
    modifier = Modifier.fillMaxWidth().height(64.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Artwork(track.picURL, modifier = Modifier.size(44.dp), shape = RoundedCornerShape(8.dp))
      Spacer(Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          track.name,
          color = AppColors.TextPrimary,
          fontSize = 17.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          track.singer,
          color = AppColors.TextMuted,
          fontSize = 14.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Box(
        modifier = Modifier
          .size(40.dp)
          .clip(CircleShape)
          .background(AppColors.AccentGreen.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          Icons.Filled.PlayArrow,
          contentDescription = "播放${track.name}",
          tint = AppColors.AccentGreen,
          modifier = Modifier.size(22.dp),
        )
      }
    }
  }
}

private data class ChartTile(val board: BoardInfo, val colors: List<Color>)

/**
 * 四平台榜单磁贴：每平台取首页榜单列表里的第一个榜（真实榜名），
 * 颜色按效果图（酷我橙 / 网易红 / QQ蓝 / 酷狗紫）。平台没勾选或没榜就不出磁贴。
 */
private fun chartTilesFor(boards: List<BoardInfo>): List<ChartTile> {
  val spec = listOf(
    SourceID.KW to listOf(Color(0xFFF08C3C), Color(0xFFD65428)),
    SourceID.WY to listOf(Color(0xFFDE5460), Color(0xFFA82C42)),
    SourceID.TX to listOf(Color(0xFF54A0DE), Color(0xFF3464BE)),
    SourceID.KG to listOf(Color(0xFF785ADC), Color(0xFF5038B4)),
  )
  return spec.mapNotNull { (source, colors) ->
    boards.firstOrNull { it.source == source }?.let { ChartTile(it, colors) }
  }
}

@Composable
private fun ChartTiles(tiles: List<ChartTile>, onSelect: (BoardInfo) -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().height(92.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    tiles.forEach { tile ->
      TvFocusable(
        onClick = { onSelect(tile.board) },
        shape = RoundedCornerShape(16.dp),
        container = Color.Transparent,
        focusedContainer = Color.Transparent,
        modifier = Modifier.weight(1f).fillMaxHeight(),
      ) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(tile.colors)),
        ) {
          Column(
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(start = 16.dp, top = 14.dp, end = 12.dp),
          ) {
            Text(
              tile.board.name,
              color = Color.White,
              fontSize = 18.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              tile.board.source.displayName,
              color = Color.White.copy(alpha = 0.85f),
              fontSize = 13.sp,
            )
          }
          Box(
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(end = 12.dp, bottom = 12.dp)
              .size(36.dp)
              .clip(CircleShape)
              .background(Color.White),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              Icons.Filled.PlayArrow,
              contentDescription = null,
              tint = Color(0xFF141A20),
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SectionHeader(
  title: String,
  subtitle: String?,
  trailing: String?,
  onTrailingClick: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
    verticalAlignment = Alignment.Bottom,
  ) {
    Text(title, color = AppColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    if (!subtitle.isNullOrBlank()) {
      Spacer(Modifier.width(10.dp))
      Text(
        subtitle,
        color = AppColors.TextMuted,
        fontSize = 13.sp,
        modifier = Modifier.padding(bottom = 4.dp),
      )
    }
    Spacer(Modifier.weight(1f))
    if (!trailing.isNullOrBlank()) {
      TvPill(
        onClick = onTrailingClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
      ) {
        Text(trailing, fontSize = 12.sp)
      }
    }
  }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun SonglistRow(items: List<com.walkman.tv.data.model.SonglistInfo>, onSelect: (com.walkman.tv.data.model.SonglistInfo) -> Unit) {
  val unique = remember(items) { items.distinctBy { "${it.source.key}_${it.id}" } }
  LazyRow(
    modifier = Modifier.focusRestorer(),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
  ) {
    items(unique, key = { "${it.source.key}_${it.id}" }) { info ->
      AlbumCard(
        picURL = info.picURL,
        title = info.name,
        // 副标题：平台 · 播放量（播放量字段有才显示，没有不编）
        subtitle = listOfNotNull(
          info.source.displayName,
          info.playCount?.takeIf { it.isNotBlank() },
        ).joinToString(" · "),
        fallbackTint = info.source.tintColor(),
        onClick = { onSelect(info) },
      )
    }
  }
}

@Composable
private fun AlbumCard(
  picURL: String?,
  title: String,
  subtitle: String?,
  fallbackTint: Color,
  onClick: () -> Unit,
) {
  Column(modifier = Modifier.width(170.dp)) {
    TvFocusable(onClick = onClick, modifier = Modifier.size(170.dp), shape = RoundedCornerShape(12.dp)) {
      Box(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))) {
        if (!picURL.isNullOrBlank()) {
          AsyncImage(
            model = picURL,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
          )
        } else {
          Box(
            modifier = Modifier.fillMaxSize().background(
              Brush.linearGradient(listOf(fallbackTint, fallbackTint.copy(alpha = 0.5f))),
            ),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              Icons.Filled.PlayArrow,
              contentDescription = null,
              tint = Color.White.copy(alpha = 0.7f),
              modifier = Modifier.size(40.dp),
            )
          }
        }
        // 右下角圆形播放钮叠加（QQ 车机版式样；点按同卡片进详情）
        Box(
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 10.dp, bottom = 10.dp)
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
    Spacer(Modifier.height(8.dp))
    Text(
      title,
      color = AppColors.TextPrimary,
      fontSize = 16.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    if (!subtitle.isNullOrBlank()) {
      Text(
        subtitle,
        color = AppColors.TextMuted,
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun LoadingPlaceholder() {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(20.dp),
  ) {
    repeat(2) {
      Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(4) {
          Box(
            modifier = Modifier
              .size(170.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(AppColors.Card),
          )
        }
      }
    }
  }
}

@Composable
private fun NoSourcesHint(onNavigate: (NavSection) -> Unit) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text("没有勾选任何音源", color = AppColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text("去设置里勾选一个音源后再来发现", color = AppColors.TextMuted, fontSize = 13.sp)
    Spacer(Modifier.height(16.dp))
    TvPill(onClick = { onNavigate(NavSection.Settings) }, selected = true) {
      Text("打开设置", fontSize = 13.sp)
    }
  }
}

private fun com.walkman.tv.data.model.SourceID.tintColor(): Color = when (this) {
  com.walkman.tv.data.model.SourceID.KW -> AppColors.SourceKw
  com.walkman.tv.data.model.SourceID.KG -> AppColors.SourceKg
  com.walkman.tv.data.model.SourceID.TX -> AppColors.SourceTx
  com.walkman.tv.data.model.SourceID.WY -> AppColors.SourceWy
  com.walkman.tv.data.model.SourceID.MG -> AppColors.SourceMg
  com.walkman.tv.data.model.SourceID.LOCAL -> AppColors.SourceLocal
}
