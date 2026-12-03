package me.aloic.lazybot.osu.service.ServiceImpl;

import me.aloic.lazybot.entity.CommandStat;
import me.aloic.lazybot.exception.LazybotRuntimeException;
import me.aloic.lazybot.monitor.CommandMonitor;
import me.aloic.lazybot.osu.dao.entity.dto.beatmap.BeatmapDTO;
import me.aloic.lazybot.osu.dao.entity.dto.osuTrack.UserDifference;
import me.aloic.lazybot.osu.dao.entity.dto.player.BeatmapUserScoreLazer;
import me.aloic.lazybot.osu.dao.entity.dto.player.PlayerInfoDTO;
import me.aloic.lazybot.osu.dao.entity.dto.plus.StatsApiUsage;
import me.aloic.lazybot.osu.dao.entity.dto.plus.StatsCount;
import me.aloic.lazybot.osu.dao.entity.po.*;
import me.aloic.lazybot.osu.dao.entity.vo.ScoreVO;
import me.aloic.lazybot.osu.dao.mapper.CustomizationMapper;
import me.aloic.lazybot.osu.dao.mapper.TipsMapper;
import me.aloic.lazybot.osu.dao.mapper.UsageMapper;
import me.aloic.lazybot.osu.service.ManageService;
import me.aloic.lazybot.osu.utils.AssetDownloadUtil;
import me.aloic.lazybot.osu.utils.OsuToolsUtil;
import me.aloic.lazybot.parameter.*;
import me.aloic.lazybot.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;


// onebot protocol can be forged so no sensitive functions here
@Service
public class ManageServiceImpl implements ManageService
{
//    private static final Map<String, Function<UpdateParameter,String>> updateMap;

    private final CommandMonitor commandMonitor;
    private final OsuToolsUtil osuToolsUtil;

    static{
//        updateMap = Map.of("avatar",ManageServiceImpl::updateAvatar,
//                "track",ManageServiceImpl::updateOsuTrack,
//                "banner",ManageServiceImpl::updateBanner);

    }

    private final CustomizationMapper customizationMapper;
    private final UsageMapper usageMapper;
    private final TipsMapper tipsMapper;
    private static final Logger logger = LoggerFactory.getLogger(ManageServiceImpl.class);

    private final DataExtractor dataExtractor;

    public ManageServiceImpl(CommandMonitor commandMonitor,
                             OsuToolsUtil osuToolsUtil,
                             CustomizationMapper customizationMapper,
                             UsageMapper usageMapper,
                             TipsMapper tipsMapper,
                             DataExtractor dataExtractor)
    {
        this.commandMonitor = commandMonitor;
        this.osuToolsUtil = osuToolsUtil;
        this.customizationMapper = customizationMapper;
        this.usageMapper = usageMapper;
        this.tipsMapper = tipsMapper;
        this.dataExtractor = dataExtractor;
    }

    @Override
    public String update(UpdateParameter params)
    {
        if(params==null || params.getType()==null)
            return "[Lazybot] 输入Update avatar 用户名 以更新头像\n输入 Update track 用户名  以更新ppmap数据\n输入Update banner 用户名 以更新用户横幅\n输入Update plus 用户名 以更新pp+数据";
        else if(params.getType().equals("avatar"))
            return updateAvatar(params);
        else if(params.getType().equals("track"))
            return updateOsuTrack(params);
        else if(params.getType().equals("banner"))
            return updateBanner(params);
        else if(params.getType().equals("plus"))
            return updatePlusReinit(params);
        else if(params.getType().equals("plusRecent"))
            return updatePlusRecent(params);
        return "[Lazybot] 输入Update avatar 用户名 以更新头像\n输入 Update track 用户名  以更新ppmap数据\n输入Update banner 用户名 以更新用户横幅\n输入Update plus 用户名 以更新pp+数据（以现BP重建）\n输入Update plusRecent 用户名 以更新pp+最近游玩数据";
    }
    private String updateAvatar(UpdateParameter params)
    {
        PlayerInfoDTO playerInfoDTO;
        if (params.getPlayerId()!=null) playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
        else playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode());

        AssetDownloadUtil.avatarAbsolutePath(playerInfoDTO,true);
        if (params.getStarMoonId()!=null) {
            try{
                AssetDownloadUtil.avatarAbsolutePathStarNoon(params.getStarMoonId(),true);
            }
            catch (LazybotRuntimeException lre)
            {
                logger.warn("starMoon avatar was found but cant be downloaded: {}",params.getStarMoonId());
            }

        }

        return "[Lazybot] 已更新用户"+playerInfoDTO.getUsername()+"的头像缓存";
    }
    private String updateBanner(UpdateParameter params)
    {
        PlayerInfoDTO playerInfoDTO;
        if (params.getPlayerId()!=null) playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
        else playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode());

        playerInfoDTO.setCover_url((AssetDownloadUtil.bannerAbsolutePath(playerInfoDTO,true)));
        return "[Lazybot] 已更新用户"+playerInfoDTO.getUsername()+"的横幅缓存";
    }
    private String updateOsuTrack(UpdateParameter params)
    {
        PlayerInfoDTO playerInfoDTO;
        if (params.getPlayerId()!=null) playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
        else playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode());
        ApiRequestStarter trackApiRequest = new ApiRequestStarter(URLBuildUtil.buildURLOfOsuTrackUpdate(playerInfoDTO.getId(),params.getMode()));
        try{
            UserDifference userDifference = trackApiRequest.executeRequest(ContentUtil.HTTP_REQUEST_TYPE_POST, UserDifference.class);
        }
        catch (Exception e) {
            throw new LazybotRuntimeException("更新Osu Track失败，是否是用户未初始化?");
        }
        return "[Lazybot] 已更新用户"+playerInfoDTO.getUsername()+"的Osu Track数据";
    }
    private String updatePlusReinit(UpdateParameter params)
    {
        PlayerInfoDTO playerInfoDTO;
        if (params.getPlayerId()!=null) playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
        else playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode());
        dataExtractor.extractPerformancePlusPlayerReinit(playerInfoDTO.getId());
        return "[Lazybot] 已重建用户"+playerInfoDTO.getUsername()+"的最佳成绩PP+数据，若想添加指定成绩请使用/add";
    }
    private String updatePlusRecent(UpdateParameter params)
    {
        PlayerInfoDTO playerInfoDTO;
        if (params.getPlayerId()!=null) playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerId(),params.getMode());
        else playerInfoDTO = dataExtractor.extractPlayerInfoDTO(params.getPlayerName(),params.getMode());
        dataExtractor.extractPerformancePlusPlayerUpdate(playerInfoDTO.getId());
        return "[Lazybot] 已更新用户"+playerInfoDTO.getUsername()+"的PP+最近游玩数据，若想添加指定成绩请使用/add";
    }

    @Override
    public String verifyBeatmap(BeatmapParameter params)
    {
        AuthorityVerifier.isAdmin(params.getUserIdentity());
        File beatmapFile;
        try{
            beatmapFile = new File(AssetDownloadUtil.beatmapPath(params.getBid(),false).toUri());
        }
        catch (Exception e) {
            return "[Lazybot] 未检索到本地缓存";
        }
        String checksum= CommonTool.calculateMD5(beatmapFile);
        BeatmapDTO beatmapDTO = dataExtractor.extractBeatmap(String.valueOf(params.getBid()),params.getMode());
        if (!checksum.equals(beatmapDTO.getChecksum())) {
            AssetDownloadUtil.beatmapPath(params.getBid(), true);
            return "[Lazybot] 校验和不匹配: " + beatmapDTO.getChecksum() + " != " + checksum;
        }
        return "[Lazybot] 校验和正常: "+checksum;
    }
    @Override
    public String updateBeatmapBackground(BeatmapParameter params)
    {
        AuthorityVerifier.isAdmin(params.getUserIdentity());
        BeatmapDTO beatmap = dataExtractor.extractBeatmap(String.valueOf(params.getBid()), params.getMode());
        try{
           AssetDownloadUtil.backgroundDownload(beatmap.getBeatmapset_id(),true);
        }
        catch (Exception e) {
            return "[Lazybot] 更新失败";
        }
        return "[Lazybot] 成功更新Set " + beatmap.getBeatmapset_id() + " 的背景";
    }

    @Override
    public String unlinkUser(GeneralParameter params)
    {
        return "";
    }
    @Override
    public String verify(VerifyParameter params)
    {
        AuthorityVerifier.isAdmin(params.getQqCode());
        if(Objects.equals(params.getType(), "view")) {
            return showUnverifiedCustomization();
        }
        else if(Objects.equals(params.getType(), "profile")) {
            return verifyProfileCustomization(params);
        }
        return "[Lazybot] 未知二级命令";
    }

    @Override
    public String addTips(ContentParameter params)
    {
            AuthorityVerifier.isAdmin(params.getUserIdentity());
            try{
                TipsPO tipsPO=new TipsPO();
                tipsPO.setContent(params.getContent());
                tipsPO.setCreated_by(String.valueOf(params.getUserIdentity()));
                tipsPO.setUpdated_by(String.valueOf(params.getUserIdentity()));
                tipsPO.setLast_updated(LocalDateTime.now());
                try{
                    tipsMapper.insert(tipsPO);
                }
                catch (Exception e){
                    throw new LazybotRuntimeException("添加提示时失败" + e.getMessage());
                }
            }
            catch (Exception e) {
                logger.error("添加提示时失败",e);
                return "[Lazybot] 添加tips失败，详情请见log";
            }
            return "[Lazybot] 成功添加";
    }

    @Override
    public String ppTest(ScoreParameter params, Long userIdentity)
    {
        BeatmapUserScoreLazer beatmapUserScoreLazer = dataExtractor.extractBeatmapUserScore(
                String.valueOf(params.getBeatmapId()), params.getPlayerId(), params.getMode(), params.getModCombination());
        ScoreVO scoreVO = osuToolsUtil.setupScoreVO(
                dataExtractor.extractBeatmap(String.valueOf(params.getBeatmapId()), params.getMode()),
                beatmapUserScoreLazer.getScore(),
                false);
        return scoreVO.getPpDetailsLocal().getOriginal().toString();
    }

    private String verifyProfileCustomization(VerifyParameter params)
    {
        customizationMapper.updateVerified(2,params.getCustomizeId());
        return "[Lazybot] 成功设置";
    }

    private String showUnverifiedCustomization()
    {
        List<ProfileCustomizationPO> profiles=customizationMapper.selectUnverified();
        StringBuffer sb = new StringBuffer("[Lazybot] 所有客制化请求均已完成审核");
        if(profiles!=null && !profiles.isEmpty()) {
            sb.delete(0,sb.length());
            for(ProfileCustomizationPO profile:profiles) {
                sb.append("ID: ").append(profile.getId()).append("\n")
                        .append("PlayerID: ").append(profile.getPlayer_id()).append("\n")
                        .append("URL: ").append(profile.getOriginal_url()).append("\n").append("\n");
            }
            sb.deleteCharAt(sb.length()-1);
        }
        return sb.toString();
    }
    @Override
    public CommandUsage commandUsage()
    {
        Map<String, CommandStat> commandStatMap = commandMonitor.getAllStats();
        LocalDateTime startTime = commandMonitor.getStartTime();
        return CommandMonitor.setupCommandUsage(commandStatMap,startTime);
    }

    @Override
    public String annualCommandUsage()
    {
        LocalDateTime now = LocalDateTime.now();
        int businessYear = now.getYear();

        if (now.getMonthValue() == 1 && now.getDayOfMonth() < 15) {
            businessYear--;
        }
        LocalDateTime start = LocalDateTime.of(businessYear, 1, 1, 0, 0);
        LocalDateTime end   = LocalDateTime.of(businessYear + 1, 1, 1, 0, 0);
        List<CommandUsage> commandUsages = usageMapper.selectByDate(start, end);
        List<LazybotUsageTimeDistribution> mergedDistribution =
                commandUsages.stream()
                        .flatMap(u -> u.getDistribution().stream())
                        .collect(Collectors.groupingBy(
                                LazybotUsageTimeDistribution::getTime,
                                Collectors.summingInt(LazybotUsageTimeDistribution::getCount)
                        ))
                        .entrySet()
                        .stream()
                        .map(e -> new LazybotUsageTimeDistribution(e.getKey(),e.getValue()))
                        .toList();

        List<LazybotUsageSource> mergedSource =
                commandUsages.stream()
                        .flatMap(u -> u.getSource().stream())
                        .collect(Collectors.groupingBy(
                                LazybotUsageSource::getName
                        ))
                        .entrySet()
                        .stream()
                        .map(e -> {
                            List<LazybotUsageSource> list = e.getValue();
                            LazybotUsageSource first = list.getFirst();
                            return new LazybotUsageSource(first.getIndex(),
                                    e.getKey(),
                                    list.stream().mapToInt(LazybotUsageSource::getCount).sum());
                        })
                        .sorted(Comparator.comparingInt(LazybotUsageSource::getCount).reversed())
                        .toList();

        List<LazybotUsageCommand> mergedCommand =
                commandUsages.stream()
                        .flatMap(u -> u.getCommand().stream())
                        .collect(Collectors.groupingBy(
                                LazybotUsageCommand::getCommand,
                                Collectors.summingInt(LazybotUsageCommand::getCount)
                        ))
                        .entrySet()
                        .stream()
                        .map(e -> new LazybotUsageCommand(e.getValue(),e.getKey()))
                        .sorted(Comparator.comparingInt(LazybotUsageCommand::getCount).reversed())
                        .toList();

        try{

            return businessYear + "年Lazybot的命令总结：\n" +
                    "总记录天数: " + commandUsages.size() + "(开始时间 " + commandUsages.getFirst().getCreated_at().toLocalDate() + "）\n" +
                    "总命令次数: " + commandUsages.stream().mapToInt(CommandUsage::getTotal).sum() + "\n\n" +
                    "最爱命令是：" + mergedCommand.getFirst().getCommand() + "指令  一共调用了 " + mergedCommand.getFirst().getCount() + " 次\n" +
                    "后四位分别为：\n" +
                    "2. " + mergedCommand.get(1).getCommand() + "指令  调用了 " + mergedCommand.get(1).getCount() + " 次\n" +
                    "3. " + mergedCommand.get(2).getCommand() + "指令  调用了 " + mergedCommand.get(2).getCount() + " 次\n" +
                    "4. " + mergedCommand.get(3).getCommand() + "指令  调用了 " + mergedCommand.get(3).getCount() + " 次\n" +
                    "5. " + mergedCommand.get(4).getCommand() + "指令  调用了 " + mergedCommand.get(4).getCount() + " 次\n\n" +
                    "最常使用的时间段是 " + mergedDistribution.getFirst().getTime() + "点  达到了 " + mergedDistribution.getFirst().getCount() + " 次\n" +
                    "其次为 " + mergedDistribution.get(1).getTime() + "点  为 " + mergedDistribution.get(1).getCount() + " 次\n" +
                    "以及 " + mergedDistribution.get(2).getTime() + "点  为 " + mergedDistribution.get(2).getCount() + " 次\n\n" +
                    "群 " + mergedSource.getFirst().getName() + "用Lazybot最多，总计 " + mergedSource.getFirst().getCount() + " 次\n" +
                    "其次为：" + mergedSource.get(1).getName() + "，使用了 " + mergedSource.get(1).getCount() + " 次\n" +
                    "第三名为：" + mergedSource.get(2).getName() + "，使用了 " + mergedSource.get(2).getCount() + " 次\n";
        }
        catch (Exception e){
            return "服务器内部生成错误，是否为数据不完整？";
        }

    }

    @Override
    public String plusServerStats(StatsParameter params)
    {
        return switch (params.getType()) {
            case "count" -> pServerStatsCount();
//            case "usage" -> pServerStatsUsage();
            case "updated" -> pServerStatsUpdated();
            default -> "[Lazybot] 未知二级指令: " + params.getType()
                    + "\n可用: count / usage / updated";
        };
    }

    private String pServerStatsCount()
    {
        StatsCount count = dataExtractor.extractStatsCount();
        return "[Lazybot] PP+服务器统计\n"
                + "总玩家数: " + count.getTotalPlayers() + "\n"
                + "昨日实际更新数: " + count.getLastDayReallyUpdatedPlayer() + "\n"
                + "近2月活跃玩家数: " + count.getActivePlayer() + "\n"
                + "已记录成绩个数: " + count.getTotalRecordedScores() + "\n"
                + "已缓存谱面个数: " + count.getTotalBeatmaps();
    }

    private String pServerStatsUsage()
    {
        Map<String, StatsApiUsage> usageMap = dataExtractor.extractStatsUsage();
        StringBuilder sb = new StringBuilder("[Lazybot] API调用统计 (自上次启动)\n");
        usageMap.values().stream()
                .sorted((a, b) -> Integer.compare(b.getTotalCount(), a.getTotalCount()))
                .forEach(u -> sb.append(u.getApiName())
                        .append(": ").append(u.getTotalCount()).append("次")
                        .append(" (成功").append(u.getSuccessCount())
                        .append("/失败").append(u.getErrorCount())
                        .append(") 平均").append(String.format("%.0f", u.getAvgLatency())).append("ms\n"));
        return sb.toString().trim();
    }

    private String pServerStatsUpdated()
    {
        Integer updated = dataExtractor.extractStatsPlayerUpdated();
        return "[Lazybot] 上次定时批量更新成功: " + (updated != null ? updated : 0) + " 名玩家";
    }

}
