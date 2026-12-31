package me.aloic.lazybot.osu.service.ServiceImpl;

import com.alibaba.fastjson2.JSON;
import desu.life.RosuFFI;
import me.aloic.lazybot.entity.command.*;
import me.aloic.lazybot.entity.po.BadgeUserShowcasePO;
import me.aloic.lazybot.entity.vo.ThumbnailClassicalVO;
import me.aloic.lazybot.exception.LazybotRuntimeException;
import me.aloic.lazybot.monitor.CompareMonitor;
import me.aloic.lazybot.monitor.ResourceMonitor;
import me.aloic.lazybot.osu.dao.entity.dto.beatmap.BeatmapDTO;
import me.aloic.lazybot.osu.dao.entity.dto.beatmap.ScoreLazerDTO;
import me.aloic.lazybot.osu.dao.entity.dto.plus.LazybotScorePerformance;
import me.aloic.lazybot.osu.dao.entity.dto.player.BeatmapUserScoreLazer;
import me.aloic.lazybot.osu.dao.entity.dto.player.PlayerInfoDTO;
import me.aloic.lazybot.osu.dao.entity.dto.plus.ScorePerformanceDTO;
import me.aloic.lazybot.osu.dao.entity.dto.starmoon.ScoreStarMoon;
import me.aloic.lazybot.osu.dao.entity.dto.starmoon.UserResponse;
import me.aloic.lazybot.osu.dao.entity.optionalattributes.beatmap.Mod;
import me.aloic.lazybot.osu.dao.entity.optionalattributes.beatmap.ModSetting;
import me.aloic.lazybot.osu.dao.entity.po.UserBindingPO;
import me.aloic.lazybot.osu.dao.entity.po.ProfileCustomizationPO;
import me.aloic.lazybot.osu.dao.entity.vo.MapPerformanceAnalysis;
import me.aloic.lazybot.osu.dao.entity.vo.*;
import me.aloic.lazybot.osu.dao.mapper.*;
import me.aloic.lazybot.osu.enums.OsuMode;
import me.aloic.lazybot.osu.enums.ScorePerformanceDimension;
import me.aloic.lazybot.osu.service.PlayerService;
import me.aloic.lazybot.osu.service.RosuPerformanceService;
import me.aloic.lazybot.osu.theme.Color.HSL;
import me.aloic.lazybot.osu.theme.preset.ProfileLightTheme;
import me.aloic.lazybot.osu.theme.preset.ProfileTheme;
import me.aloic.lazybot.osu.utils.*;
import me.aloic.lazybot.parameter.*;
import me.aloic.lazybot.util.*;
import org.apache.commons.collections4.CollectionUtils;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import me.aloic.rosupp.RosuPpException;
import me.aloic.rosupp.AlgorithmVersion;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Service
public class PlayerServiceImpl implements PlayerService
{
    private static final Logger logger = LoggerFactory.getLogger(PlayerServiceImpl.class);
    private final DataExtractor dataExtractor;
    private final CustomizationMapper customizationMapper;
    private final BadgeShowcaseMapper badgeMapper;
    private final UserBindingMapper userBindingMapper;
    private final OsuToolsUtil osuToolsUtil;
    private final AssetDownloader assetDownloader;
    private final RosuPerformanceService rosuPerformanceService;

    private static final PPPlusPerformance EMPTY_PPPLUS_STATS;

    static{
        EMPTY_PPPLUS_STATS=PPPlusPerformance.initializeAsNumber(1D);
    }

    public PlayerServiceImpl(DataExtractor dataExtractor,
                             CustomizationMapper customizationMapper,
                             BadgeShowcaseMapper badgeMapper,
                             UserBindingMapper userBindingMapper,
                             OsuToolsUtil osuToolsUtil,
                             AssetDownloader assetDownloader,
                             RosuPerformanceService rosuPerformanceService)
    {
        this.dataExtractor = dataExtractor;
        this.customizationMapper = customizationMapper;
        this.badgeMapper = badgeMapper;
        this.userBindingMapper = userBindingMapper;
        this.osuToolsUtil = osuToolsUtil;
        this.assetDownloader = assetDownloader;
        this.rosuPerformanceService = rosuPerformanceService;
    }

    private void logRecalculationAlgorithm(String command, LazybotCommandParameter params)
    {
        AlgorithmVersion algorithm = selectedAlgorithm(params);
        logger.info("[PP Recalc] command={}, mode={}, algorithm={} ({})", command, params.getMode(), algorithm.name(), algorithm.stableKey());
    }

    private AlgorithmVersion selectedAlgorithm(LazybotCommandParameter params)
    {
        return params.getAlgorithmVersion() != null
                ? params.getAlgorithmVersion()
                : rosuPerformanceService.defaultAlgorithm();
    }

    private boolean usesHistoricalAlgorithm(LazybotCommandParameter params)
    {
        return selectedAlgorithm(params) != RosuAlgorithmVersionUtil.LATEST;
    }

    private static <T> List<T> selectBpRange(List<T> scores, BplistParameter params)
    {
        int fromIndex = params.getFrom() - 1;
        if (fromIndex >= scores.size()) {
            throw new LazybotRuntimeException("超出能索引的最大距离，当前范围起点为: " + params.getFrom() + ", 最大为: " + scores.size());
        }
        int toIndex = Math.min(params.getTo(), scores.size());
        return new ArrayList<>(scores.subList(fromIndex, toIndex));
    }


    @Override
    public ScoreVO getUserHighestScoreOnMap(ScoreParameter params)
    {
        logRecalculationAlgorithm("score", params);
        int playerId = params.getPlayerId();
        boolean easterTrigger = CommonTool.shouldTriggerEaster();
        if(params.getVersion()==4) {
            easterTrigger=true;
            params.setVersion(1);
        }
        if (easterTrigger && !Objects.equals(params.getMode(), "osu")) easterTrigger=false;
        PlayerInfoDTO player = null;
        if (params.getPlayerName()!=null) {
            player=dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode());
            playerId = player.getId();
        }
        BeatmapUserScoreLazer beatmapUserScoreLazer = dataExtractor.extractBeatmapUserScore(
                String.valueOf(params.getBeatmapId()),
                playerId,
                params.getMode(),
                params.getModCombination()
        );
        ScoreVO scoreVO = osuToolsUtil.setupScoreVO(
                dataExtractor.extractBeatmap(String.valueOf(params.getBeatmapId()), params.getMode()),
                beatmapUserScoreLazer.getScore(),
                false,
                params.getAlgorithmVersion());
        verifyBeatmapsCache(scoreVO);
        if(easterTrigger) {
            if (player==null) player=dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
            scoreVO.setRawPlayerData(player);
            params.setVersion(727);
        }
        if (params.getChannelId()!=null && params.getChannelId()!=1919810L)
            CompareMonitor.saveRecentBeatmap(params.getChannelId(), scoreVO.getBeatmap().getBid());
       return scoreVO;
    }
    @Override
    public PPPlusScore getUserHighestScoreOnMapPlus(ScoreParameter params) throws Exception
    {
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("QuadraGrid样式仅支持Std模式，因为其他模式没有PP+数据");
        ScoreVO scoreVO = getUserHighestScoreOnMap(params);
        return setupPlusScore(scoreVO);
    }

    @Override
    public ScoreVO getUserHighestPpOnMap(ScoreParameter params) throws Exception
    {
        logRecalculationAlgorithm("pp", params);
        PlayerInfoDTO player = getTargetPlayerInfoDTO(params);
        List<ScoreLazerDTO> scoreList = dataExtractor.extractBeatmapUserScoreAll(params.getBeatmapId(), player.getId(), params.getMode());
        if (scoreList == null || scoreList.isEmpty()) {
            throw new LazybotRuntimeException("没有找到" + player.getUsername() + "在" + params.getBeatmapId() + "上的成绩");
        }
        BeatmapDTO beatmapDTO = dataExtractor.extractBeatmap(String.valueOf(params.getBeatmapId()), params.getMode());
        boolean shouldRankByLocalPp = params.getAlgorithmVersion() != null && params.getAlgorithmVersion() != RosuAlgorithmVersionUtil.LATEST;
        Path beatmapPath = AssetDownloadUtil.beatmapPath(beatmapDTO.getId(), false);
        AlgorithmVersion algorithm = selectedAlgorithm(params);
        ScoreLazerDTO best = scoreList.stream()
                .max(Comparator.comparingDouble(score -> rankingPp(score, beatmapPath, shouldRankByLocalPp, algorithm)))
                .orElseThrow(() -> new LazybotRuntimeException("没有找到可渲染的最高PP成绩"));
        best.setUser(player);
        boolean easterTrigger = CommonTool.shouldTriggerEaster();
        if (params.getVersion() == 4) {
            easterTrigger = true;
            params.setVersion(1);
        }
        if (easterTrigger && !Objects.equals(params.getMode(), "osu")) {
            easterTrigger = false;
        }
        ScoreVO scoreVO = osuToolsUtil.setupScoreVO(beatmapDTO, best, false, params.getAlgorithmVersion());
        verifyBeatmapsCache(scoreVO);
        if (easterTrigger) {
            scoreVO.setRawPlayerData(player);
            params.setVersion(727);
        }
        if (params.getChannelId() != null && params.getChannelId() != 1919810L) {
            CompareMonitor.saveRecentBeatmap(params.getChannelId(), scoreVO.getBeatmap().getBid());
        }
        return scoreVO;
    }


    @Override
    public UserAllScore getUserAllScoresOnMap(ScoreParameter params) throws Exception {
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);

        List<ScoreLazerDTO> scoreList = dataExtractor.extractBeatmapUserScoreAll(params.getBeatmapId(), playerInfoDTO.getId(), params.getMode());
        if (scoreList==null || scoreList.isEmpty()) throw new LazybotRuntimeException("没有找到" + playerInfoDTO.getUsername() +"在" + params.getBeatmapId()+ "上的成绩");
        List<MapScore> mapScoreList=TransformerUtil.mapScoreTransform(scoreList);

        OsuToolsUtil.setupPlayerStatics(mapScoreList,playerInfoDTO);
        BeatmapDTO beatmapDTO = dataExtractor.extractBeatmap(String.valueOf(params.getBeatmapId()),params.getMode());
        BeatmapPerformance beatmapPerformance=TransformerUtil.beatmapPerformanceTransform(beatmapDTO);
        mapScoreList = setupMapScores(mapScoreList, beatmapPerformance, Comparator.comparing(MapScore::getPp), beatmapDTO.getChecksum());
        if (params.getChannelId()!=null && params.getChannelId()!=1919810L)
            CompareMonitor.saveRecentBeatmap(params.getChannelId(), params.getBeatmapId());
        return new UserAllScore(mapScoreList,beatmapPerformance);
    }
    @Override
    public BeatmapStatistics getBeatmapStatisticsWithImaginaryParams(BeatmapStatisticsParameter params) throws Exception {
        BeatmapStatistics result = prepareBasicBeatmapStatistics(params);
        rosuPerformanceService.setupBeatmapStatistics(result, params.getAlgorithmVersion());

        double weightAim = Math.pow(result.getPerformance().getAimPP(), 1.1);
        double weightSpeed = Math.pow(result.getPerformance().getSpdPP(), 1.1);
        double weightAccuracy = Math.pow(result.getPerformance().getAccPP(), 1.1);
        double weightReading = Math.pow(result.getPerformance().getReadPP(), 1.1);
        double totalWeight = weightAim + weightSpeed + weightAccuracy + weightReading;
        int ratioAim = (int) Math.round(weightAim * 100.0 / totalWeight);
        int ratioSpeed = (int) Math.round(weightSpeed * 100.0 / totalWeight);
        int ratioReading = (int) Math.round(weightReading * 100.0 / totalWeight);
        result.setPpBreakdownRatioChain(ratioAim +"%-" + ratioSpeed+"%-" + ratioReading+"%-"+ (100-ratioAim-ratioSpeed-ratioReading) +"%");
        ModCalculatorUtil.afterModMapInfo(result.getBeatmap(), result.getImaginaryMods());
        return result;
    }

    private BeatmapStatistics prepareBasicBeatmapStatistics(BeatmapStatisticsParameter params){
        logRecalculationAlgorithm("map", params);
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("暂不支持其他模式，请等待更新");

        BeatmapDTO beatmapDTO = dataExtractor.extractBeatmap(String.valueOf(params.getBeatmapId()),params.getMode());
        BeatmapPerformance beatmapPerformance=TransformerUtil.beatmapPerformanceTransform(beatmapDTO);

        BeatmapStatistics result = new BeatmapStatistics(beatmapPerformance,params.getTargetAccuracy());
        try{
            PlayerInfoDTO mapper = dataExtractor.extractPlayerInfoDTO(beatmapPerformance.getCreator().trim(),params.getMode());
            result.setMapperAvatarUrl(OsuToolsUtil.getOsuAvatarUrl(mapper));
        }
        catch (Exception e)
        {
            logger.warn("Beatmap creator not found for {}",beatmapDTO.getId());
        }
        result.setMapBackgroundUrl(osuToolsUtil.getBeatmapUrl(result.getBeatmap().getSid()));
        result.setMode(OsuMode.getMode(params.getMode()));
        if (params.getModCombination()!=null)
            result.setImaginaryMods(OsuToolsUtil.wireModEntities(List.of(params.getModCombination().split("(?<=\\G.{2})"))));
        else
            result.setImaginaryMods(new ArrayList<>());
        if (params.getApproachRate() != null
                || params.getCircleSize() != null
                || params.getOverallDifficulty() != null) {
            ModSetting daSetting = new ModSetting();
            daSetting.setApproach_rate(params.getApproachRate());
            daSetting.setCircle_size(params.getCircleSize());
            daSetting.setOverall_difficulty(params.getOverallDifficulty());
            result.getImaginaryMods().add(new Mod("DA", daSetting));
        }
        return result;
    }

    @Override
    public MapPerformanceAnalysis getMapPpAnalysis(BeatmapStatisticsParameter params) {
        BeatmapStatistics context = prepareBasicBeatmapStatistics(params);
        ModCalculatorUtil.afterModMapInfo(context.getBeatmap(), context.getImaginaryMods());
        return rosuPerformanceService.analyzeBeatmapPerformance(context);
    }



    @Override
    public ThumbnailClassicalVO thumbnailClassicalScore(ThumbnailParameter params)
    {
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);
        List<ScoreLazerDTO> scoreList = dataExtractor.extractBeatmapUserScoreAll(params.getBeatmapId(), playerInfoDTO.getId(), params.getMode());
        if (scoreList==null || scoreList.isEmpty()) throw new LazybotRuntimeException("没有找到" + playerInfoDTO.getUsername() +"在" + params.getBeatmapId()+ "上的成绩");
        scoreList.get(params.getIndex()-1).setUser(playerInfoDTO);
        ScoreVO scoreVO = osuToolsUtil.setupScoreVO(
                dataExtractor.extractBeatmap(String.valueOf(params.getBeatmapId()), params.getMode()),
                scoreList.get(params.getIndex()-1),
                false);
        if (!scoreVO.getIsLazer()) {
            scoreVO.setModJSON(scoreVO.getModJSON().stream().filter(mod -> !mod.getAcronym().equals("CL")).toList());
        }
        return setupThumbnailClassicalVO(params, playerInfoDTO, scoreVO);
    }


    @Override
    public ThumbnailClassicalVO thumbnailClassicalRecent(ThumbnailParameter params)
    {
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);
        List<ScoreLazerDTO> scoreList = dataExtractor.extractRecentScoreList(playerInfoDTO.getId(), 1, params.getIndex(), params.getMode());
        if(params.getIndex()>scoreList.size()) {
            throw new LazybotRuntimeException("超出能索引的最大距离，当前为: "+params.getIndex()+", 最大为: " + scoreList.size());
        }
        scoreList.get(params.getIndex()-1).setUser(playerInfoDTO);
        ScoreVO scoreVO = osuToolsUtil.setupScoreVO(
                dataExtractor.extractBeatmap(String.valueOf(scoreList.get(params.getIndex() - 1).getBeatmap_id()), params.getMode()),
                scoreList.get(params.getIndex()-1),
                false);
        if (!scoreVO.getIsLazer())
        {
            scoreVO.setModJSON(scoreVO.getModJSON().stream().filter(mod -> !mod.getAcronym().equals("CL")).toList());
        }
        verifyBeatmapsCache(scoreVO);
        return setupThumbnailClassicalVO(params, playerInfoDTO, scoreVO);
    }

    @NotNull
    public ThumbnailClassicalVO setupThumbnailClassicalVO(ThumbnailParameter params, PlayerInfoDTO playerInfoDTO, ScoreVO scoreVO)
    {
        PlayerInfoVO info = OsuToolsUtil.setupPlayerInfoVO(playerInfoDTO);
        ThumbnailClassicalVO tbc = new ThumbnailClassicalVO(info,scoreVO,params.getComment(),
                params.getPosition()==null ? null:String.valueOf(params.getPosition())
        );
        if (params.getAttributes()!=null && !params.getAttributes().isEmpty())
        {
            tbc.setAttributes(params.getAttributes());
        }
        return tbc;
    }

    @Override
    public ScoreVO getUserRecentScoreList(RecentParameter params, int type)
    {
        logRecalculationAlgorithm(type == 1 ? "pr" : "recent", params);
        boolean easterTrigger = CommonTool.shouldTriggerEaster();
        if(params.getVersion()==4) {
            easterTrigger=true;
            params.setVersion(1);
        }
        if (easterTrigger && !Objects.equals(params.getMode(), "osu")) easterTrigger=false;

        PlayerInfoDTO player = null;
        if (params.getPlayerName()!=null) {
            player=dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode());
            params.setPlayerId(player.getId());
        }
        List<ScoreLazerDTO> scoreList = dataExtractor.extractRecentScoreList(params.getPlayerId(), type, params.getIndex(), params.getMode());
        if(params.getIndex()>scoreList.size()) {
            throw new LazybotRuntimeException("当前超出能索引的最大距离，当前为: "+params.getIndex());
        }
        ScoreVO scoreVO = osuToolsUtil.setupScoreVO(
                dataExtractor.extractBeatmap(String.valueOf(scoreList.get(params.getIndex() - 1).getBeatmap_id()), params.getMode()),
                scoreList.get(params.getIndex() - 1),
                false,
                params.getAlgorithmVersion());
        verifyBeatmapsCache(scoreVO);
        if(easterTrigger) {
            if (player==null) player=dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
            scoreVO.setRawPlayerData(player);
            params.setVersion(727);
        }
        if (params.getChannelId()!=null && params.getChannelId()!=1919810L)
            CompareMonitor.saveRecentBeatmap(params.getChannelId(), scoreVO.getBeatmap().getBid());
        return scoreVO;
    }



    @Override
    public PPPlusScore getUserRecentScoreListPlus(RecentParameter params, int type) throws RosuFFI.FFIException
    {
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("QuadraGrid样式仅支持Std模式，因为其他模式没有PP+数据");
        ScoreVO scoreVO = getUserRecentScoreList(params, type);
        return setupPlusScore(scoreVO);
    }

    @Override
    public ScoreVO getUserBestPerformanceSingle(BpParameter params)
    {
        logRecalculationAlgorithm("bp", params);
        boolean easterTrigger = CommonTool.shouldTriggerEaster();
        if(params.getVersion()==4) {
            easterTrigger=true;
            params.setVersion(1);
        }
        if (easterTrigger && !Objects.equals(params.getMode(), "osu")) easterTrigger=false;

        PlayerInfoDTO player = null;
        if (params.getPlayerName()!=null) {
            player=dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode());
            params.setPlayerId(player.getId());
        }
        List<ScoreLazerDTO> scoreDTO = dataExtractor.extractUserBestScoreList(
                String.valueOf(params.getPlayerId()),
                params.getIndex()-1,
                params.getMode());

        ScoreVO scoreVO = osuToolsUtil.setupScoreVO(
                dataExtractor.extractBeatmap(String.valueOf(scoreDTO.getFirst().getBeatmap_id()),params.getMode()),
                scoreDTO.getFirst(),
                false,
                params.getAlgorithmVersion());
        verifyBeatmapsCache(scoreVO);
        if (params.getChannelId()!=null && params.getChannelId()!=1919810L)
            CompareMonitor.saveRecentBeatmap(params.getChannelId(), scoreVO.getBeatmap().getBid());

        if(easterTrigger) {
            if (player==null) player=dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
            scoreVO.setRawPlayerData(player);
            params.setVersion(727);
        }

        return scoreVO;
    }

    @Override
    public ScoreVO getUserBestPerformanceSingleStarMoon(BpParameter params)
    {
        logRecalculationAlgorithm("bp-starmoon", params);
        List<ScoreStarMoon> score = dataExtractor.extractPlayerPerformanceStarMoon(
                String.valueOf(params.getPlayerId()),
                params.getMode(),
                params.getSubRuleset().getDescribe());
        ScoreStarMoon targetScore;
        try{
            targetScore = score.get(params.getIndex()-1);
        }
        catch (Exception e) {
            throw new LazybotRuntimeException("超出能索引的最大距离，当前为: "+params.getIndex()+", 最大为: " + score.size());
        }
        UserResponse user = dataExtractor.extractPlayerStarMoon(params.getPlayerId());

        ScoreVO scoreVO = osuToolsUtil.setupScoreVO(targetScore,
                user,
                params.getMode(),
                false,
                params.getAlgorithmVersion());
        verifyBeatmapsCache(scoreVO);
        if (params.getChannelId()!=null && params.getChannelId()!=1919810L)
            CompareMonitor.saveRecentBeatmap(params.getChannelId(), scoreVO.getBeatmap().getBid());
        return scoreVO;
    }

    @Override
    public PPPlusScore getUserBestPerformanceSinglePlus(BpParameter params) throws RosuFFI.FFIException
    {
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("QuadraGrid样式仅支持Std模式，因为其他模式没有PP+数据");
        ScoreVO scoreVO = getUserBestPerformanceSingle(params);
        return setupPlusScore(scoreVO);
    }


    @Override
    public PlayerScoreList bplistCardView(BplistParameter params)
    {
        logRecalculationAlgorithm("bpcard", params);
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);
        PlayerInfoVO info = OsuToolsUtil.setupPlayerInfoVO(playerInfoDTO);
        if (usesHistoricalAlgorithm(params)) {
            AlgorithmVersion algorithm = selectedAlgorithm(params);
            List<ScoreLazerDTO> allScoreDtos = dataExtractor.extractUserBestAll(
                    String.valueOf(playerInfoDTO.getId()), params.getMode());
            List<ScoreVO> allScores = TransformerUtil.scoreTransformForList(allScoreDtos);

            osuToolsUtil.recalculateScoreList(allScores, algorithm);
            allScores.forEach(score -> score.setPp(score.getPpDetailsLocal().getCurrentPP()));
            allScores.sort(Comparator.comparing(ScoreVO::getPp).reversed());

            List<ScoreVO> selectedScores = selectBpRange(allScores, params);
            osuToolsUtil.setupScoreBackgrounds(selectedScores);
            return new PlayerScoreList(selectedScores, info);
        }
        List<ScoreLazerDTO> scoreDTOS=dataExtractor.extractUserBestScoreList(
                String.valueOf(playerInfoDTO.getId()),
                params.getTo()-params.getFrom()+1,
                params.getFrom()-1,
                params.getMode());
        List<ScoreVO> scoreVOArray = osuToolsUtil.setUpImageStatic(
                TransformerUtil.scoreTransformForList(scoreDTOS), params.getAlgorithmVersion());
        return new PlayerScoreList(scoreVOArray, info);
    }
    @Override
    public PlayerScoreList bplistCardViewStarMoon(BplistParameter params)
    {
        logRecalculationAlgorithm("bpcard-starmoon", params);
        List<ScoreStarMoon> score = dataExtractor.extractPlayerPerformanceStarMoon(
                String.valueOf(params.getPlayerId()),
                params.getMode(),
                params.getSubRuleset().getDescribe());
        List<ScoreStarMoon> scoreList = score.stream().limit(params.getTo()).toList();
        UserResponse user = dataExtractor.extractPlayerStarMoon(params.getPlayerId());
        List<ScoreVO> scoreVOArray = osuToolsUtil.setUpImageStatic(
                TransformerUtil.scoreTransformForList(scoreList,user,params.getMode()),
                params.getAlgorithmVersion());
        return new PlayerScoreList(scoreVOArray, TransformerUtil.userTransform(user, params.getSubRuleset(), params.getMode()));
    }


    @Override
    public PlayerScoreList bpScoreFilter(ScoreFilterParameter params) throws Exception
    {
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);
        PlayerInfoVO info = OsuToolsUtil.setupPlayerInfoVO(playerInfoDTO);
        CompletableFuture<List<ScoreLazerDTO>> futurePage1 = CompletableFuture.supplyAsync(() ->
                dataExtractor.extractUserBestScoreList(String.valueOf(info.getId()), 100, 0, params.getMode())
        );
        CompletableFuture<List<ScoreLazerDTO>> futurePage2 = CompletableFuture.supplyAsync(() ->
                dataExtractor.extractUserBestScoreList(String.valueOf(info.getId()), 100, 101, params.getMode())
        );

        List<ScoreLazerDTO> scoreDTOList = futurePage1.get();
        if (scoreDTOList.size() < 110) {
            scoreDTOList.addAll(futurePage2.get());
        }

        for(int i=0;i<scoreDTOList.size();i++) {
            scoreDTOList.get(i).setPosition(i);
        }
        osuToolsUtil.setupModStats(scoreDTOList);
        List<ScoreLazerDTO> filteredScores = scoreDTOList.stream()
                .filter(score -> params.getFilters().stream().allMatch(f -> f.filter(score)))
                .sorted(Comparator.comparing(ScoreLazerDTO::getPp).reversed())
                .limit(51)
                .toList();
        if(filteredScores.isEmpty()) throw new LazybotRuntimeException("没有找到符合条件的bp");

        List<ScoreVO> scoreVOList=TransformerUtil.scoreTransformForListWithIndex(filteredScores);
        osuToolsUtil.setUpImageStatic(scoreVOList);
        return new PlayerScoreList(scoreVOList,info);
    }

    @Override
    public PlayerScoreList playRecentSeries(SeriesParameter params, int type, int style)
    {
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);
        PlayerInfoVO info = OsuToolsUtil.setupPlayerInfoVO(playerInfoDTO);
        int maxIndex = params.getMaxIndex()>50 ? 50 : params.getMaxIndex();
        List<ScoreLazerDTO> scoreDTOS= dataExtractor.extractRecentScoreList(
                info.getId(),
                type,
                maxIndex,
                params.getMode());
        if (style==0)
        {
            List<ScoreVO> scoreVOArray = osuToolsUtil.setUpImageStatic(TransformerUtil.scoreTransformForList(scoreDTOS));
            return new PlayerScoreList(scoreVOArray,info);
        }
        else {
            List<ScoreSequence> scoreSequences=TransformerUtil.scoreSequenceListTransform(scoreDTOS,true);
            osuToolsUtil.setUpImageStaticSequence(scoreSequences);
            return new PlayerScoreList(info, scoreSequences);
        }
    }

    @Override
    public PlayerScoreList getPlayerTodayNewBps(TodaybpParameter params)
    {
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);

        PlayerInfoVO info = OsuToolsUtil.setupPlayerInfoVO(playerInfoDTO);
        List<ScoreLazerDTO> scoreDTOList=dataExtractor.extractUserBestAll(
                String.valueOf(info.getId()), params.getMode());
        //Why not directly filter scoreDTOs? cuz we need this procedure to set up Indexes
        List<ScoreVO> scoreVOList=TransformerUtil.scoreTransformForList(scoreDTOList);
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of("UTC+0"));
        scoreVOList = scoreVOList.stream()
                .filter(score -> {
                    ZonedDateTime scoreTime = ZonedDateTime.parse(score.getCreate_at(), DateTimeFormatter.ISO_OFFSET_DATE_TIME);
                    return scoreTime.isAfter(now.minusDays(params.getMaxDays()));
                }).collect(Collectors.toList());
        if(scoreVOList.isEmpty()) throw new LazybotRuntimeException("没有找到符合条件的bp");

        osuToolsUtil.setUpImageStatic(scoreVOList);
        return new PlayerScoreList(scoreVOList,info);
    }


    @Override
    public ComparePlayerBpList bpvs(BpvsParameter params)throws Exception
    {
        CompletableFuture<PlayerInfoDTO> playerInfoFuture = CompletableFuture.supplyAsync(() -> {
            try {
                PlayerInfoDTO dto;
                if (params.getPlayerName()!=null) dto= dataExtractor.extractPlayerInfoDTO(params.getPlayerName(), params.getMode());
                else dto= dataExtractor.extractPlayerInfoDTO(params.getPlayerId(), params.getMode());
                dto.setAvatar_url(AssetDownloadUtil.avatarAbsolutePath(dto, false));
                return dto;
            } catch (Exception e) {
                throw new LazybotRuntimeException("异步获取玩家" + params.getPlayerName() + "数据失败"+ e.getMessage());
            }
        }, VirtualThreadExecutorHolder.VIRTUAL_EXECUTOR);

        CompletableFuture<PlayerInfoDTO> comparePlayerInfoFuture = CompletableFuture.supplyAsync(() -> {
            try {
                PlayerInfoDTO dto = dataExtractor.extractPlayerInfoDTO(params.getComparePlayerName(), params.getMode());
                dto.setAvatar_url(AssetDownloadUtil.avatarAbsolutePath(dto, false));
                return dto;
            } catch (Exception e) {
                throw new LazybotRuntimeException("异步获取玩家" + params.getComparePlayerName() + "数据失败"+ e.getMessage());
            }
        }, VirtualThreadExecutorHolder.VIRTUAL_EXECUTOR);

        CompletableFuture<ComparePlayerBpList> resultFuture = playerInfoFuture.thenCombineAsync(comparePlayerInfoFuture, (playerInfoDTO, comparePlayerInfoDTO) -> {
            try {
                if (Objects.equals(playerInfoDTO.getId(), comparePlayerInfoDTO.getId())) throw new LazybotRuntimeException("你不能和自己对比");
                CompletableFuture<List<ScoreLazerDTO>> scoreFuture = CompletableFuture.supplyAsync(() ->
                        dataExtractor.extractUserBestScoreList(String.valueOf(playerInfoDTO.getId()), 100, 0, params.getMode()),
                        VirtualThreadExecutorHolder.VIRTUAL_EXECUTOR);

                CompletableFuture<List<ScoreLazerDTO>> compareScoreFuture = CompletableFuture.supplyAsync(() ->
                        dataExtractor.extractUserBestScoreList(String.valueOf(comparePlayerInfoDTO.getId()), 100, 0, params.getMode()),
                        VirtualThreadExecutorHolder.VIRTUAL_EXECUTOR);

                List<ScoreLazerDTO> scoreDTOS = scoreFuture.get();
                List<ScoreLazerDTO> compareScoreDTOS = compareScoreFuture.get();

                return new ComparePlayerBpList(scoreDTOS, playerInfoDTO, compareScoreDTOS, comparePlayerInfoDTO);
            }
            catch (LazybotRuntimeException e) {
                throw e;
            }
            catch (Exception e) {
                throw new LazybotRuntimeException("[bpvs指令] 异步获取玩家" + params.getPlayerName() + " bp数据失败: "+ e.getMessage());
            }
        });
        return resultFuture.get();
    }


    @Override
    public NoChokeListVO noChoke(GeneralParameter params, int type)
    {
        logRecalculationAlgorithm(type == 1 ? "no1miss" : "nochoke", params);
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);

        List<ScoreLazerDTO> originalScoreArray=dataExtractor.extractUserBestAll(
                String.valueOf(playerInfoDTO.getId()), params.getMode());

        NoChokeListVO noChokeListVO=osuToolsUtil.setupNoChokeList(
                OsuToolsUtil.setupPlayerInfoVO(playerInfoDTO),
                TransformerUtil.scoreTransformForList(originalScoreArray),
                type,
                params.getAlgorithmVersion());
        noChokeListVO.setScoreList(noChokeListVO.getScoreList().stream().limit(51).collect(Collectors.toList()));
        return noChokeListVO;
    }

    @Override
    public PlayerScoreList noReading(GeneralParameter params)
    {
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);

        List<ScoreLazerDTO> originalScoreArray = dataExtractor.extractUserBestAll(
                String.valueOf(playerInfoDTO.getId()), params.getMode());

        PlayerInfoVO info = OsuToolsUtil.setupPlayerInfoVO(playerInfoDTO);
        List<ScoreVO> scoreList = osuToolsUtil.setupNoReadingScoreList(
                info,
                TransformerUtil.scoreTransformForList(originalScoreArray));
        return new PlayerScoreList(
                scoreList.stream().limit(51).collect(Collectors.toList()),
                info);
    }

    @Override
    public PlayerScoreList maxReading(GeneralParameter params)
    {
        PlayerInfoDTO playerInfoDTO = getTargetPlayerInfoDTO(params);

        List<ScoreLazerDTO> originalScoreArray = dataExtractor.extractUserBestAll(
                String.valueOf(playerInfoDTO.getId()), params.getMode());

        PlayerInfoVO info = OsuToolsUtil.setupPlayerInfoVO(playerInfoDTO);
        List<ScoreVO> scoreList = osuToolsUtil.setupMaxReadingScoreList(
                info,
                TransformerUtil.scoreTransformForList(originalScoreArray));
        return new PlayerScoreList(
                scoreList.stream().limit(51).collect(Collectors.toList()),
                info);
    }

    @Override
    public PlayerInfoVO getPlayerInfoVO(GeneralParameter params) {
        return getPlayerInfoVO(params, null);
    }

    @Override
    public PlayerInfoVO getPlayerInfoVO(GeneralParameter params, UserBindingPO requesterBinding) {
        PlayerInfoVO playerInfoVO = OsuToolsUtil.setupPlayerInfoVO(
                getTargetPlayerInfoWithBinding(params, requesterBinding).player());
        playerInfoVO.setMode(params.getMode());
        return playerInfoVO;
    }
    @Override
    public MoelleuxCard cardMoelleux(CardMoelleuxParameter params) throws Exception {
        return cardMoelleux(params, null);
    }

    @Override
    public MoelleuxCard cardMoelleux(CardMoelleuxParameter params, UserBindingPO requesterBinding) throws Exception {
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("此样式仅支持osu模式，请输入/card &使用老版样式");
        PlayerInfoVO playerInfoVO = OsuToolsUtil.setupPlayerInfoVO(
                getTargetPlayerInfoWithBinding(params, requesterBinding).player());
        playerInfoVO.setMode(params.getMode());
        PPPlusPerformance performance;
        try{
            performance=dataExtractor.extractPerformancePlusPlayerTotal(playerInfoVO.getId());
        }
        catch (Exception e) {
            performance=EMPTY_PPPLUS_STATS;
//            throw new LazybotRuntimeException("Pp+数据获取失败，请稍后再试");
            logger.info("PP+数据暂时无法获取，以默认对象渲染");
        }
        List<ScoreLazerDTO> scoreDTOS=dataExtractor.extractUserBestScoreList(
                String.valueOf(playerInfoVO.getId()),
                4,
                0,
                params.getMode());
        List<ScoreVO> scoreVOArray = osuToolsUtil.setUpImageStatic(TransformerUtil.scoreTransformForList(scoreDTOS));
        PlayerInfoMoelleux playerInfoMoelleux=new PlayerInfoMoelleux(playerInfoVO,
                scoreVOArray,
                performance);
        HSL mainColor = CommonTool.getDominantHSLColorThief(new File(playerInfoVO.getAvatarUrl()));

        boolean isTooDarkOrBright = mainColor.getSaturation()<4 || mainColor.getLightness()>94;
        boolean isLowSaturation = mainColor.getSaturation()<18;
        boolean enableWhiteMask = params.getVersion()!=2;
        if (isTooDarkOrBright) {
            isLowSaturation=false;
        }
        if (params.getVersion()==3) {
            isLowSaturation=false;
        }
        if (params.getVersion()==4) {
            isLowSaturation=true;
        }
        int primaryHue;
        if (params.getOverrideHue()!=null) {
            primaryHue = params.getOverrideHue();
        }
        else{
            primaryHue = isTooDarkOrBright?361:mainColor.getHue();
        }
        return new MoelleuxCard(playerInfoMoelleux, primaryHue, isLowSaturation, enableWhiteMask);
    }

    @Override
    public MoelleuxCard cardMoelleuxTrimmed(CardMoelleuxParameter params) throws Exception {
        return cardMoelleuxTrimmed(params, null);
    }

    @Override
    public MoelleuxCard cardMoelleuxTrimmed(CardMoelleuxParameter params, UserBindingPO requesterBinding) throws Exception {
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("此样式仅支持osu模式");
        PlayerInfoDTO player = getTargetPlayerInfoWithBinding(params, requesterBinding).player();
        PlayerInfoVO playerInfoVO = OsuToolsUtil.setupPlayerInfoVO(player);
        playerInfoVO.setMode(params.getMode());
        PPPlusPerformance performance;
        try{
            performance=dataExtractor.extractPerformancePlusPlayerTotal(playerInfoVO.getId());
        }
        catch (LazybotRuntimeException e) {
            performance=EMPTY_PPPLUS_STATS;
            logger.warn("Trim Card内部Pp+数据获取失败，以改为默认对象");
        }
        playerInfoVO.setBannerUrl(AssetDownloadUtil.bannerAbsolutePath(player,false));
        PlayerInfoMoelleux playerInfoMoelleux=new PlayerInfoMoelleux(playerInfoVO,
                null,
                performance);
        HSL mainColor = CommonTool.getDominantHSLColorThief(new File(playerInfoVO.getAvatarUrl()));

        boolean isTooDarkOrBright = mainColor.getSaturation()<4 || mainColor.getLightness()>94;
        if (isTooDarkOrBright)
        {
            mainColor = CommonTool.getDominantHSLColorThief(new File(playerInfoVO.getAvatarUrl()));
            isTooDarkOrBright = mainColor.getSaturation()<4 || mainColor.getLightness()>94;
            playerInfoVO.setBannerUrl(playerInfoVO.getAvatarUrl());
        }
        int primaryHue;
        if (params.getOverrideHue()!=null) {
            primaryHue = params.getOverrideHue();
        }
        else{
            primaryHue = isTooDarkOrBright?361:mainColor.getHue();
        }
        return new MoelleuxCard(playerInfoMoelleux, primaryHue);
    }


    @Override
    public PerformancePlusProfile getPerformancePlusPlayerInfo(GeneralParameter params)
    {
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("Pp+目前仅支持osu模式");
        try{
            PlayerInfoVO playerInfoVO = OsuToolsUtil.setupPlayerInfoVO(getTargetPlayerInfoDTO(params));
            playerInfoVO.setMode(params.getMode());
            if (playerInfoVO.getPrimaryColor()==333) playerInfoVO.setPrimaryColor(208);
            PPPlusPerformance performance;
            try{
                performance=dataExtractor.extractPerformancePlusPlayerTotal(playerInfoVO.getId());
            }
            catch (Exception e)
            {
                e.printStackTrace();
                throw new LazybotRuntimeException("PP+附属服务离线，请等待其恢复服务后重试");
            }
            return new PerformancePlusProfile(performance,playerInfoVO);
        }
        catch (LazybotRuntimeException e) {
            throw e;
        }
        catch (Exception e){
            logger.error("Pp+服务正在维护或生成失败，请稍后再试.params:{}", JSON.toJSONString(params), e);
            throw new LazybotRuntimeException("Pp+服务正在维护或生成失败，请稍后再试");
        }

    }
    @Override
    public PlusScorePerformance getPerformanceDimensionList(PlusListParameter params)
    {
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("此功能为PP+相关，仅支持osu模式");
        PlayerInfoDTO player = getTargetPlayerInfoDTO(params);
        PlayerInfoVO playerInfoVO = OsuToolsUtil.setupPlayerInfoVO(player);

        List<ScorePerformanceDTO> scores;
        ScorePerformanceDimension dimension =  ScorePerformanceDimension.getDimension(params.getDimension());
        try{
            scores=dataExtractor.extractPerformancePlusDimension(playerInfoVO.getId(),
                    dimension,
                    params.getFrom()-1,
                    params.getTo()-params.getFrom()+1
            );
        }
        catch (LazybotRuntimeException e) {
            throw new LazybotRuntimeException("获取出错，你可能需要先 /ppp 初始化你的个人资料: " + e.getMessage());

        }
        PlusScorePerformance playerPerformance=new PlusScorePerformance(scores);
        playerPerformance.setScores(osuToolsUtil.setupScorePerformanceList(playerPerformance.getScores()));
        playerPerformance.setName(playerInfoVO.getPlayerName());
        playerPerformance.setOffset(params.getFrom()-1);
        playerPerformance.setAvatarUrl(playerInfoVO.getAvatarUrl());
        playerPerformance.setDimension(dimension.getShowcase());
        return playerPerformance;
    }


    @Override
    public AddScorePlus addScoreForPerformancePlus(ScoreParameter params)
    {
        if (!Objects.equals(params.getMode(), "osu")) throw new LazybotRuntimeException("Pp+相关操作目前仅支持osu模式");
        try{
            if (params.getPlayerName()!=null) params.setPlayerId(dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode()).getId());
            BeatmapUserScoreLazer beatmapUserScoreLazer = dataExtractor.extractBeatmapUserScore(
                    String.valueOf(params.getBeatmapId()),
                    params.getPlayerId(),
                    params.getMode(),
                    params.getModCombination()
            );
            ScoreVO scoreVO = osuToolsUtil.setupScoreVO(
                    dataExtractor.extractBeatmap(String.valueOf(params.getBeatmapId()), params.getMode()),
                    beatmapUserScoreLazer.getScore(),
                    false);
            LazybotScorePerformance score=dataExtractor.extractPerformancePlusAddScore(params.getPlayerId(),params.getBeatmapId());

            return new AddScorePlus(scoreVO, score);
        }
        catch (LazybotRuntimeException e) {
            throw e;
        }
        catch (Exception e){
            logger.error("成绩添加失败 ", e);
            throw new LazybotRuntimeException("成绩添加失败");
        }
    }

    @Override
    public ProfileInfo profile(ProfileParameter params) throws Exception {
        return profile(params, null);
    }

    @Override
    public ProfileInfo profile(ProfileParameter params, UserBindingPO requesterBinding) throws Exception {
        DataExtractor.PlayerInfoWithBinding target = getTargetPlayerInfoWithBinding(params, requesterBinding);
        PlayerInfoVO playerInfoVO = OsuToolsUtil.setupPlayerInfoVO(target.player());
        ProfileCustomizationPO customizationPO=customizationMapper.selectById(playerInfoVO.getId());
        playerInfoVO.setMode(params.getMode());
        List<ScoreLazerDTO> scoreDTOS=dataExtractor.extractUserBestScoreList(String.valueOf(playerInfoVO.getId()), 6, 0, params.getMode());
        List<ScoreVO> scoreVOArray= osuToolsUtil.setUpImageStatic(TransformerUtil.scoreTransformForList(scoreDTOS));
        playerInfoVO.setBps(scoreVOArray);
        ProfileTheme theme;
        String defaultBackground=ResourceMonitor.getResourcePath().toAbsolutePath()+ "/static/assets/whitespace_" +CommonTool.randomNumberGenerator(3) +".png";
        if (customizationPO!=null) {
            CustomizeServiceImpl.validateProfileCustomizationCache(customizationPO);
            if(customizationPO.getVerified()>0){
                playerInfoVO.setProfileBackgroundUrl(ResourceMonitor.getResourcePath().toAbsolutePath()+ "/osuFiles/playerCustomization/profile/" + playerInfoVO.getId() +".jpg");
                if(customizationPO.getHue()!=null)
                    theme=ProfileTheme.getInstance(customizationPO.getPreferred_type(),customizationPO.getHue());
                else
                    theme=ProfileTheme.getInstance(customizationPO.getPreferred_type(),CommonTool.getDominantHueColorThief(new File(playerInfoVO.getProfileBackgroundUrl())));
            }
            else {
                playerInfoVO.setProfileBackgroundUrl(defaultBackground);
                theme=ProfileLightTheme.createInstance(192);
            }
        }
        else {
            playerInfoVO.setProfileBackgroundUrl(defaultBackground);
            theme=ProfileLightTheme.createInstance(192);
        }
        UserBindingPO userToken = target.binding();
        if (userToken!=null) params.setLazybotId(userToken.getId());
        List<BadgeUserShowcasePO> badges = badgeMapper.selectByUserId(params.getLazybotId());

        return new ProfileInfo(playerInfoVO, theme, badges);
    }

    @Override
    public String nameToId(NameToIdParameter params) {
        StringBuilder builder = new StringBuilder();
        for(String name:params.getTargets()){
            name=name.trim();
            PlayerInfoDTO playerInfoDTO = dataExtractor.extractPlayerInfoDTO(name,params.getMode());
            if(playerInfoDTO.getId()==null){
                builder.append(name).append(" --> ")
                        .append("没这B人\n");
            }
            else {
                builder.append(playerInfoDTO.getUsername()).append(" --> ").append(playerInfoDTO.getId()).append("\n");
            }
        }
        return "[Lazybot] " + builder;
    }
    @Override
    public PlayerScoreList bplistListView(BplistParameter params)
    {
        logRecalculationAlgorithm("bplist", params);
        PlayerInfoVO info = OsuToolsUtil.setupPlayerInfoVO(getTargetPlayerInfoDTO(params));
        if (usesHistoricalAlgorithm(params)) {
            AlgorithmVersion algorithm = selectedAlgorithm(params);
            List<ScoreLazerDTO> allScoreDtos = dataExtractor.extractUserBestAll(
                    String.valueOf(info.getId()), params.getMode());
            List<ScoreSequence> allScores = TransformerUtil.scoreSequenceListTransform(allScoreDtos, true);

            osuToolsUtil.recalculateScoreSequenceList(allScores, algorithm);
            allScores.forEach(score -> score.setPp(score.getPpDetails().getCurrentPP()));
            allScores.sort(Comparator.comparing(ScoreSequence::getPp).reversed());
            for (int i = 0; i < allScores.size(); i++) {
                ScoreSequence score = allScores.get(i);
                score.setPositionInList(i);
                double nextPp = i + 1 < allScores.size() ? allScores.get(i + 1).getPp() : score.getPp();
                score.setDifferenceBetweenNextScore((int) Math.round(score.getPp() - nextPp));
            }
            List<ScoreSequence> selectedScores = selectBpRange(allScores, params);
            for (int i = 0; i < selectedScores.size(); i++) {
                selectedScores.get(i).setPositionInList(i);
            }
            osuToolsUtil.setupScoreSequenceBackgrounds(selectedScores);
            return new PlayerScoreList(info, selectedScores);
        }
        List<ScoreLazerDTO> scoreDTOS=dataExtractor.extractUserBestScoreList(
                String.valueOf(info.getId()),
                params.getTo()-params.getFrom()+1,
                params.getFrom()-1,
                params.getMode());
        List<ScoreSequence> scoreSequences=TransformerUtil.scoreSequenceListTransform(scoreDTOS,false);
        osuToolsUtil.setUpImageStaticSequence(scoreSequences, params.getAlgorithmVersion());
        return new PlayerScoreList(info,scoreSequences);
    }

    @Override
    public UserAllScore scoreRank(ScoreParameter params) throws Exception {
        List<UserBindingPO> users = dataExtractor.extractPlayerInfoByUserIdBatch(params.getGroupUserIds());
        if(CollectionUtils.isEmpty(users)) {
            throw new LazybotRuntimeException("当前群聊没有人绑定账号");
        }
        List<CompletableFuture<MapScore>> futures = users.stream()
                .map(player -> CompletableFuture.supplyAsync(() -> {
                    try {
                        RateLimiterHolder.acquire();

                        ScoreLazerDTO score = dataExtractor.extractBeatmapUserScore(
                                params.getBeatmapId().toString(),
                                player.getPlayer_id(),
                                params.getMode(),
                                params.getModCombination()
                        ).getScore();

                        if (score != null) {
                            MapScore mapScore = TransformerUtil.mapScoreTransform(score);
                            PlayerInfoDTO playerInfoDTO = new PlayerInfoDTO();
                            playerInfoDTO.setId(player.getPlayer_id());
                            playerInfoDTO.setAvatar_url(player.getAvatar_url());
                            OsuToolsUtil.setupPlayerStatics(mapScore, playerInfoDTO);
                            mapScore.setPlayerName(player.getPlayer_name());
                            return mapScore;
                        }
                    } catch (LazybotRuntimeException e) {
                        // 忽略并返回 null
                    } catch (Exception e) {
                        logger.warn("请求失败: {}", e.getMessage());
                    }
                    return null;
                }, VirtualThreadExecutorHolder.VIRTUAL_EXECUTOR))
                .toList();

        // 等待全部任务完成并收集结果
        List<MapScore> mapScores = futures.stream()
                .map(CompletableFuture::join)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(MapScore::getScore).reversed())
                .limit(30)
                .collect(Collectors.toList());


        BeatmapPerformance beatmapPerformance = TransformerUtil.beatmapPerformanceTransform(dataExtractor.extractBeatmap(String.valueOf(params.getBeatmapId()),params.getMode()));
        // 调用svg渲染
        mapScores = setupMapScores(mapScores, beatmapPerformance, Comparator.comparing(MapScore::getScore), beatmapPerformance.getChecksum());
        return new UserAllScore(mapScores, beatmapPerformance);
    }

    @NotNull
    private List<MapScore> setupMapScores(List<MapScore> mapScores, BeatmapPerformance beatmapPerformance, Comparator<MapScore> comparing, String checksum) throws IOException
    {
        var beatmapPath = AssetDownloadUtil.beatmapPath(beatmapPerformance.getBid(), false);
        beatmapPerformance.setDifficultyAttributes(
                rosuPerformanceService.calculateDifficulty(beatmapPath, beatmapPerformance.getMode().getDescribe()));
        beatmapPerformance.setBgUrl(assetDownloader.beatmapBackgroundAbsolutePath(beatmapPerformance.getSid()));
        beatmapPerformance.setLengthBonus(CommonTool.lengthBonusCalc(beatmapPerformance.getCountCircles()+beatmapPerformance.getCountSliders()+beatmapPerformance.getCountSpinners()));
        try {
            rosuPerformanceService.setupMapScorePerformances(beatmapPath, mapScores);
            for (MapScore mapScore:mapScores) {
                mapScore.setupBpm(mapScore,beatmapPerformance);
            }
        }
        catch (RosuPpException e) {
            throw e;
        }
        catch (Exception e) {
            logger.error(e.getMessage());
            throw new LazybotRuntimeException("Error during recalculations/重算成绩时出错: " + e.getMessage());
        }
        mapScores=mapScores.stream().sorted(comparing.reversed()).toList();
        verifyBeatmapsCache(beatmapPerformance.getBid(), checksum);
        return mapScores;
    }


    private boolean verifyBeatmapsCache(ScoreVO scoreVO) {
       return verifyBeatmapsCache(scoreVO.getBeatmap().getBid(),scoreVO.getBeatmap().getChecksum());
    }
    private boolean verifyBeatmapsCache(Integer bid, String checksum) {
        String checksum2=CommonTool.calculateMD5(new File(AssetDownloadUtil.beatmapPath(bid,false).toUri()));
        if (!checksum2.equals(checksum)) {
            logger.warn("Checksum mismatch, downloading beatmap: {} != {}", checksum2, checksum);
            AssetDownloadUtil.beatmapPath(bid, true);
            return false;
        }
        logger.info("地图哈希值匹配正常: {}", checksum);
        return true;
    }


    private PlayerInfoDTO getTargetPlayerInfoDTO(LazybotCommandParameter params)
    {
        PlayerInfoDTO playerInfoDTO;
        if (params.getPlayerName()==null || params.getPlayerName().isEmpty()) playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
        else playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerName().trim(),params.getMode());
        return playerInfoDTO;
    }

    private DataExtractor.PlayerInfoWithBinding getTargetPlayerInfoWithBinding(LazybotCommandParameter params,
                                                                              UserBindingPO knownBinding)
    {
        if (params.getPlayerName() == null || params.getPlayerName().isEmpty()) {
            return dataExtractor.extractPlayerInfoWithBinding(params.getPlayerId(), params.getMode(), knownBinding);
        }
        return dataExtractor.extractPlayerInfoWithBinding(params.getPlayerName().trim(), params.getMode(), knownBinding);
    }

    private PPPlusScore setupPlusScore(ScoreVO scoreVO) throws RosuFFI.FFIException
    {
        PPPlusScore scorePlus = new PPPlusScore(scoreVO);
        scorePlus.setPlusPerformance(PlusPPUtil.calcPPPlusStats(String.valueOf(AssetDownloadUtil.beatmapPath(scoreVO,false).toAbsolutePath()),scoreVO));
        scorePlus.setMaxPerformance(PlusPPUtil.calcMaxPPPlusStats(String.valueOf(AssetDownloadUtil.beatmapPath(scoreVO,false).toAbsolutePath()),scoreVO));
        return scorePlus;
    }

    private double rankingPp(ScoreLazerDTO score, Path beatmapPath, boolean forceLocal, AlgorithmVersion algorithm)
    {
        if (!forceLocal && score.getPp() != null) {
            return score.getPp();
        }
        Double pp = rosuPerformanceService.calculateCurrentPerformance(beatmapPath, score, algorithm).getCurrentPP();
        return pp == null ? 0 : pp;
    }


}
