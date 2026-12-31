package me.aloic.lazybot.command.badge;

import com.mikuac.shiro.core.Bot;
import me.aloic.lazybot.annotation.LazybotCommandMapping;
import me.aloic.lazybot.annotation.SkipLazybotCommandPreprocessing;
import me.aloic.lazybot.command.LazybotSlashCommand;
import me.aloic.lazybot.component.TestOutputTool;
import me.aloic.lazybot.entity.CommandHelp;
import me.aloic.lazybot.entity.CommandParameter;
import me.aloic.lazybot.parameter.BadgeUserActionParameter;
import me.aloic.lazybot.service.BadgeService;
import me.aloic.lazybot.shiro.event.LazybotSlashCommandEvent;
import me.aloic.lazybot.util.AuthorityVerifier;
import me.aloic.lazybot.util.CommandResultHandler;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
@Deprecated
//@LazybotCommandMapping({"bum"})
@SkipLazybotCommandPreprocessing
@Component
public class BadgeUserManageCommand implements LazybotSlashCommand
{
    private final BadgeService badgeService;
    private final TestOutputTool testOutputTool;

    private final Long identity;
    private final Boolean testEnabled;

    public BadgeUserManageCommand(BadgeService badgeService,
                                  TestOutputTool testOutputTool,
                                  @Value("${lazybot.test.identity}") Long identity,
                                  @Value("${lazybot.test.enabled}") Boolean testEnabled)
    {
        this.badgeService = badgeService;
        this.testOutputTool = testOutputTool;
        this.identity = identity;
        this.testEnabled = testEnabled;
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) throws Exception
    {
       //not implemented yet
    }

    @Override
    public void execute(Bot bot, LazybotSlashCommandEvent event) throws Exception
    {
        BadgeUserActionParameter parameter = setupParameter(event);
        if (parameter.getActionType() == BadgeUserActionParameter.BadgeManageType.ADD)
            CommandResultHandler.sendMessageToGroupOnebot(bot,event,
                    badgeService.addBadgeToUser(parameter)
            );
        if (parameter.getActionType() == BadgeUserActionParameter.BadgeManageType.REMOVE)
            CommandResultHandler.sendMessageToGroupOnebot(bot,event,
                    badgeService.removeBadgeFromUser(parameter)
            );
    }

    @Override
    public void execute(LazybotSlashCommandEvent event) throws Exception
    {
        BadgeUserActionParameter parameter = setupParameter(event);
        if (parameter.getActionType() == BadgeUserActionParameter.BadgeManageType.ADD)
            testOutputTool.writeStringToFile(badgeService.addBadgeToUser(parameter));
        else if (parameter.getActionType() == BadgeUserActionParameter.BadgeManageType.REMOVE)
            testOutputTool.writeStringToFile(badgeService.removeBadgeFromUser(parameter));
    }

    private BadgeUserActionParameter setupParameter(LazybotSlashCommandEvent event)
    {
        BadgeUserActionParameter params = BadgeUserActionParameter.analyzeParameter(event.getCommandParameters());
        if (!testEnabled) AuthorityVerifier.isAdmin(event.getMessageEvent().getSender().getUserId());
        else AuthorityVerifier.isAdmin(identity);
        return params;
    }

    @Override
    public CommandHelp commandHelp()
    {
        return new CommandHelp("Badge User Manage","Bum",
                        "[管理员] 管理用户拥有的Badge",
                        "Aloic", null, "2025-10-22")
                        .code("CM-039")
                        .addExample("/Bum add 11:2")
                        .addExample("/Bum rm 11:2")
                        .addOption(new CommandParameter("Type","String","二级命令类型", CommandParameter.ParameterType.REQUIRED))
                        .addOption(new CommandParameter("Content","Custom","添加内容，格式为<playerId>:<badgeId>", CommandParameter.ParameterType.REQUIRED));
    }

}
