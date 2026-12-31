package me.aloic.lazybot.osu.utils;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import me.aloic.lazybot.osu.dao.entity.dto.player.PlayerInfoDTO;
import me.aloic.lazybot.osu.dao.entity.optionalattributes.player.Statistics;
import me.aloic.lazybot.osu.dao.entity.po.PlayerStatisticsPO;
import me.aloic.lazybot.osu.dao.entity.po.PlayerStatsWatchPO;
import me.aloic.lazybot.osu.dao.mapper.PlayerStatsWatchMapper;
import me.aloic.lazybot.osu.enums.OsuMode;
import me.aloic.lazybot.osu.enums.SupportedSubServer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

@Slf4j
@Component
public class PlayerStatsWatchManager
{
    private final PlayerStatsWatchMapper watchMapper;
    private final Cache<WatchKey, Boolean> recentlyActive;

    public PlayerStatsWatchManager(PlayerStatsWatchMapper watchMapper,
                                   @Value("${lazybot.player-stats.watch-refresh-minutes:60}") long watchRefreshMinutes)
    {
        this.watchMapper = watchMapper;
        this.recentlyActive = Caffeine.newBuilder()
                .maximumSize(100_000)
                .expireAfterWrite(Duration.ofMinutes(Math.max(1, watchRefreshMinutes)))
                .build();
    }

    public static boolean isActiveUser(Statistics stats) {
        return stats != null && stats.getGlobal_rank() != null;
    }

    public static boolean isActiveUser(PlayerStatisticsPO row) {
        return row != null && row.getGlobalRank() != null;
    }

    public void recordPlayerActivity(int osuUserId, int mode, int subserver, boolean active)
    {
        watchMapper.upsert(buildRecord(osuUserId, mode, subserver, active));
        cacheActivity(osuUserId, mode, subserver, active);
    }

    public void recordPlayerActivityBatch(List<PlayerStatsWatchPO> watches)
    {
        if (watches == null || watches.isEmpty()) {
            return;
        }
        watchMapper.upsertBatch(watches);
        for (PlayerStatsWatchPO watch : watches) {
            if (watch == null || watch.getId() == null
                    || watch.getMode() == null || watch.getSubserver() == null) {
                continue;
            }
            cacheActivity(watch.getId(), watch.getMode(), watch.getSubserver(),
                    Boolean.TRUE.equals(watch.getActive()));
        }
    }

    private void cacheActivity(int osuUserId, int mode, int subserver, boolean active)
    {
        WatchKey key = new WatchKey(osuUserId, mode, subserver);
        if (active) {
            recentlyActive.put(key, Boolean.TRUE);
        }
        else {
            // 快照判定为不活跃时清掉本地缓存，让下次真实查询可以重新激活
            recentlyActive.invalidate(key);
        }
    }

    public static PlayerStatsWatchPO buildRecord(int osuUserId, int mode, int subserver, boolean active)
    {
        PlayerStatsWatchPO watch = new PlayerStatsWatchPO();
        watch.setId(osuUserId);
        watch.setMode(mode);
        watch.setSubserver(subserver);
        watch.setActive(active);
        return watch;
    }

    public void activateIfPlayerIsActive(PlayerInfoDTO player, String requestedMode)
    {
        if (player == null || player.getId() == null) {
            return;
        }
        Integer mode = resolveModeToValue(requestedMode, player);
        if (mode == null || !isActiveUser(player.getStatistics())) {
            return;
        }
        int subserver = SupportedSubServer.STABLE.getValue();
        WatchKey key = new WatchKey(player.getId(), mode, subserver);
        if (recentlyActive.getIfPresent(key) != null) {
            return;
        }
        recordPlayerActivity(player.getId(), mode, subserver, true);
    }

    private Integer resolveModeToValue(String requestedMode, PlayerInfoDTO player)
    {
        String raw = (requestedMode == null || requestedMode.isBlank())
                ? player.getPlaymode()
                : requestedMode;
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            OsuMode mode = OsuMode.getMode(raw);
            if (mode == OsuMode.Default) {
                return null;
            }
            return mode.getValue();
        }
        catch (Exception e) {
            log.warn("Cannot resolve snapshot mode from '{}'", raw);
            return null;
        }
    }

    private record WatchKey(int userId, int mode, int subserver)
    {
    }
}
