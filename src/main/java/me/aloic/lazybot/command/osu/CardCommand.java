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
import me.aloic.lazybot.osu.enums.OsuMode;
import me.aloic.lazybot.osu.service.PlayerService;
import me.aloic.lazybot.parameter.CardMoelleuxParameter;
import me.aloic.lazybot.parameter.GeneralParameter;
import me.aloic.lazybot.shiro.event.LazybotSlashCommandEvent;
import me.aloic.lazybot.util.CommandResultHandler;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import org.springframework.stereotype.Component;
import me.aloic.lazybot.entity.CommandSummary;
import java.util.List;

@Component
@LazybotCommandMapping({"card"})
public class CardCommand implements LazybotSlashCommand
{
    private final PlayerService playerService;
    private final CommandDatabaseProxy proxy;
    private final TestOutputTool testOutputTool;

    public CardCommand(PlayerService playerService,
                       CommandDatabaseProxy proxy,
                       TestOutputTool testOutputTool)
    {
        this.playerService = playerService;
        this.proxy = proxy;
        this.testOutputTool = testOutputTool;
    }

    private static final CommandSummary SUMMARY = new CommandSummary(
            CommandSummary.Category.OSU,
            "Card",
            List.of(),
            "[userName]",
            "/card Aloic",
            "查询个人资料, 生成小型卡片样式",
            "");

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
        GeneralParameter params=new GeneralParameter(playerName,
                OsuMode.getMode(OptionMappingTool.getOptionOrDefault(event.getOption("mode"), String.valueOf(tokenPO.getDefault_mode()))).getDescribe());
        params.validateParams();
        CommandResultHandler.uploadImageToDiscord(event,
                RendererDistributor.renderPlayerInfoVOToCard(playerService.getPlayerInfoVO(params, tokenPO)));
    }

    @Override
    public void execute(Bot bot, LazybotSlashCommandEvent event) throws Exception
    {
        UserBindingPO tokenPO = proxy.getUserBinding(event);
        if (event.getScorePanelVersion()==1)

            CommandResultHandler.uploadImageToOnebot(bot,event,
                    RendererDistributor.renderPlayerInfoVOToCard(playerService.getPlayerInfoVO(setupParameterGeneral(event, tokenPO), tokenPO)));
        else
        {
            CommandResultHandler.uploadImageToOnebot(bot,event,
                    RendererDistributor.renderMoelleuxCard(playerService.cardMoelleux(setupParameter(event, tokenPO), tokenPO)));
        }
    }

    @Override
    public void execute(LazybotSlashCommandEvent event) throws Exception
    {
        UserBindingPO tokenPO = proxy.getUserBinding(event);
        if (event.getScorePanelVersion()==1)
            testOutputTool.saveImageToLocal(
                    RendererDistributor.renderPlayerInfoVOToCard(playerService.getPlayerInfoVO(setupParameterGeneral(event, tokenPO), tokenPO)));
        else
            testOutputTool.saveImageToLocal(
                    RendererDistributor.renderMoelleuxCard(playerService.cardMoelleux(setupParameter(event, tokenPO), tokenPO)));
    }

    public static CardMoelleuxParameter setupParameter(LazybotSlashCommandEvent event, UserBindingPO tokenPO)
    {
        CardMoelleuxParameter params=CardMoelleuxParameter.analyzeParameter(event.getCommandParameters());
        CardMoelleuxParameter.setupDefaultValue(params,tokenPO);
        params.setVersion(event.getScorePanelVersion());
        if(event.getOsuMode()!=null)
            params.setMode(event.getOsuMode().getDescribe());
        params.validateParams();
        return params;
    }

    private GeneralParameter setupParameterGeneral(LazybotSlashCommandEvent event, UserBindingPO tokenPO)
    {
        GeneralParameter params=GeneralParameter.analyzeParameter(event.getCommandParameters());
        GeneralParameter.setupDefaultValue(params,tokenPO);
        params.setVersion(event.getScorePanelVersion());
        if(event.getOsuMode()!=null)
            params.setMode(event.getOsuMode().getDescribe());
        params.validateParams();
        return params;
    }
    @Override
    public CommandHelp commandHelp()
    {
        //2024-03-22 (原版) / 2025-08-05 (Moelleux样式)
        return new CommandHelp("Card","Card",
                        "查询个人资料, 生成小型卡片样式",
                        "Aloic", "Aloic", "2024-03-22")
                .code("CM-004")
                .headline("Small Profile Card")
                .availability("STD ONLY")
                        .addExample("/Card")
                        .addExample("/Card Aloic")
                        .addExample("/Card Aloic hue=340 &&&")
                        .addOption(new CommandParameter("PlayerName","String","查询的玩家名称", CommandParameter.ParameterType.OPTIONAL))
                        .addOption(new CommandParameter("Hue","Custom","覆盖默认取色算法的色相值，格式为hue=100，色相为0至360的整数，超出会取余", CommandParameter.ParameterType.OPTIONAL))
                        .addOption(new CommandParameter("Version","Custom","一个&则以原版样式输出，两个&将会禁用BP白色蒙层，三个&将强制以中等对比度输出，四个&以低对比度输出", CommandParameter.ParameterType.OPTIONAL));
    }
}
