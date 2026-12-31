package me.aloic.lazybot.command.badge;

import com.mikuac.shiro.common.utils.MsgUtils;
import com.mikuac.shiro.core.Bot;
import me.aloic.lazybot.annotation.LazybotCommandMapping;
import me.aloic.lazybot.command.LazybotSlashCommand;
import me.aloic.lazybot.component.CommandDatabaseProxy;
import me.aloic.lazybot.component.TestOutputTool;

import me.aloic.lazybot.entity.CommandHelp;
import me.aloic.lazybot.entity.CommandParameter;
import me.aloic.lazybot.parameter.BadgeParameter;
import me.aloic.lazybot.service.BadgeService;
import me.aloic.lazybot.shiro.event.LazybotSlashCommandEvent;
import me.aloic.lazybot.util.CommandResultHandler;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import org.springframework.stereotype.Component;

@Deprecated
//im planning disable all badge commands since it is kinda useless and poorly coded
//@LazybotCommandMapping({"badge"})
@Component
public class BadgeCommand implements LazybotSlashCommand
{
    private final BadgeService badgeService;
    private final CommandDatabaseProxy proxy;
    private final TestOutputTool testOutputTool;

    public BadgeCommand(BadgeService badgeService,
                        CommandDatabaseProxy proxy,
                        TestOutputTool testOutputTool)
    {
        this.badgeService = badgeService;
        this.proxy = proxy;
        this.testOutputTool = testOutputTool;
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) throws Exception
    {
       //not implemented yet
    }

    @Override
    public void execute(Bot bot, LazybotSlashCommandEvent event) throws Exception
    {
        BadgeParameter badgeParameter=BadgeParameter.analyzeParameter(event.getCommandParameters());
        switch(badgeParameter.getType())
        {
            case LIST -> CommandResultHandler.sendMessageToGroupOnebot(bot,event,
                    badgeService.showUserAllBadgeText(proxy.getUserBinding(event).getId()));
            case VIEW -> CommandResultHandler.sendMessageWithImageToGroupOnebot(bot,event,
                    badgeService.showUserOwnedSingleBadge(proxy.getUserBinding(event).getId(),badgeParameter.getIndex()));
            case SET -> CommandResultHandler.sendMessageToGroupOnebot(bot,event,
                    badgeService.userSetShowcaseBadge(proxy.getUserBinding(event).getId(),badgeParameter.getIndexes()));
            case CLEAR -> CommandResultHandler.sendMessageToGroupOnebot(bot,event,
                    badgeService.clearUserShowcaseBadge(proxy.getUserBinding(event).getId()));
        }
    }

    @Override
    public void execute(LazybotSlashCommandEvent event) throws Exception
    {
        BadgeParameter badgeParameter=BadgeParameter.analyzeParameter(event.getCommandParameters());

        switch(badgeParameter.getType())
        {
            case LIST ->  testOutputTool.writeStringToFile(badgeService.showUserAllBadgeText(proxy.getUserBinding(event).getId()));
            case VIEW -> testOutputTool.saveImageAndTextToLocal(badgeService.showUserOwnedSingleBadge(proxy.getUserBinding(event).getId(),badgeParameter.getIndex()));
            case SET -> testOutputTool.writeStringToFile(badgeService.userSetShowcaseBadge(proxy.getUserBinding(event).getId(),badgeParameter.getIndexes()));
            case CLEAR -> testOutputTool.writeStringToFile(badgeService.clearUserShowcaseBadge(proxy.getUserBinding(event).getId()));
        }
    }

    @Override
    public CommandHelp commandHelp()
    {
        return new CommandHelp("Badge","Badge",
                        "查询自己拥有的Badge，以及查询Badge详情",
                        "Aloic", null, "2025-10-22")
                        .code("CM-037")
                        .addExample("/Badge list")
                        .addExample("/Badge view 1")
                        .addExample("/Badge Set 1,2,3")
                        .addExample("/Badge Clear")
                        .addOption(new CommandParameter("Type","String","二级命令类型，List查看列表，View查看指定Badge详情，Set设置展示Badge，上限四个，Clear清除设置的展示Badge", CommandParameter.ParameterType.REQUIRED))
                        .addOption(new CommandParameter("Index","Integer","仅限View，索引值", CommandParameter.ParameterType.OPTIONAL))
                        .addOption(new CommandParameter("Indexes","Custom","仅限Set，索引值，格式为1,2,3", CommandParameter.ParameterType.OPTIONAL));
    }

}
