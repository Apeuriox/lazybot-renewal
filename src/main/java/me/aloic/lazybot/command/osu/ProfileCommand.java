package me.aloic.lazybot.command.osu;

import com.mikuac.shiro.core.Bot;
import me.aloic.lazybot.annotation.LazybotCommandMapping;
import me.aloic.lazybot.command.LazybotSlashCommand;
import me.aloic.lazybot.component.CommandDatabaseProxy;
import me.aloic.lazybot.component.TestOutputTool;
import me.aloic.lazybot.discord.util.ErrorResultHandler;
import me.aloic.lazybot.discord.util.OptionMappingTool;
import me.aloic.lazybot.entity.CommandHelp;
import me.aloic.lazybot.entity.CommandParameter;
import me.aloic.lazybot.graphics.render.RendererDistributor;
import me.aloic.lazybot.osu.dao.entity.po.UserBindingPO;
import me.aloic.lazybot.osu.dao.mapper.CustomizationMapper;
import me.aloic.lazybot.osu.enums.OsuMode;
import me.aloic.lazybot.osu.service.PlayerService;
import me.aloic.lazybot.parameter.ProfileParameter;
import me.aloic.lazybot.shiro.event.LazybotSlashCommandEvent;
import me.aloic.lazybot.util.CommandResultHandler;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import org.springframework.stereotype.Component;
import me.aloic.lazybot.entity.CommandSummary;
import java.util.List;

@Component
@LazybotCommandMapping({"profile","info"})
public class ProfileCommand implements LazybotSlashCommand
{
    private final PlayerService playerService;
    private final CommandDatabaseProxy proxy;
    private final TestOutputTool testOutputTool;

    public ProfileCommand(PlayerService playerService,
                          CommandDatabaseProxy proxy,
                          TestOutputTool testOutputTool)
    {
        this.playerService = playerService;
        this.proxy = proxy;
        this.testOutputTool = testOutputTool;
    }

    private static final CommandSummary SUMMARY = new CommandSummary(
            CommandSummary.Category.OSU,
            "Profile",
            List.of("info"),
            "[userName]",
            "/profile Aloic",
            "查询个人资料",
            "背景可使用 /customize 自定义");
    @Override
    public void execute(SlashCommandInteractionEvent event) throws Exception
    {
        event.deferReply().queue();
        UserBindingPO tokenPO = proxy.getUserBinding(event);
        if (tokenPO == null) {
            ErrorResultHandler.createNotBindOsuError(event);
            return;
        }
        String playerName = OptionMappingTool.getOptionOrDefault(event.getOption("user"), tokenPO.getPlayer_name());
        ProfileParameter params=new ProfileParameter(playerName,
                OsuMode.getMode(OptionMappingTool.getOptionOrDefault(event.getOption("mode"), String.valueOf(tokenPO.getDefault_mode()))).getDescribe());
        params.validateParams();
        CommandResultHandler.uploadImageToDiscord(event,
                RendererDistributor.renderProfileInfo(
                playerService.profile(params, tokenPO)));
    }

    @Override
    public void execute(Bot bot, LazybotSlashCommandEvent event) throws Exception
    {
        UserBindingPO tokenPO = proxy.getUserBinding(event);
        CommandResultHandler.uploadImageToOnebot(bot,event,
                RendererDistributor.renderProfileInfo(
                playerService.profile(setupParameter(event, tokenPO), tokenPO))
        );
    }

    @Override
    public void execute(LazybotSlashCommandEvent event) throws Exception
    {
        UserBindingPO tokenPO = proxy.getUserBinding(event);
        testOutputTool.saveImageToLocal(RendererDistributor.renderProfileInfo(
                playerService.profile(setupParameter(event, tokenPO), tokenPO))
        );
    }
    private ProfileParameter setupParameter(LazybotSlashCommandEvent event, UserBindingPO tokenPO)
    {
        ProfileParameter params=ProfileParameter.analyzeParameter(event.getCommandParameters());
        ProfileParameter.setupDefaultValue(params,tokenPO);
        if(event.getOsuMode()!=null)
            params.setMode(event.getOsuMode().getDescribe());
        params.validateParams();
        return params;
    }
    @Override
    public CommandHelp commandHelp()
    {
        return new CommandHelp("Player Info","Info, Profile",
                        "查询玩家的个人资料，背景可自定义",
                        "Aloic", "Slayemus, Aloic", "2025-02-12")
                .code("CM-021")
                .headline("User Profile")
                .availability("ALL MODE")
                        .addExample("/Profile")
                        .addExample("/Info Aloic")
                        .addOption(new CommandParameter("PlayerName","String","查询的玩家名称", CommandParameter.ParameterType.OPTIONAL));
    }
}
