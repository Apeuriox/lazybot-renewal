package me.aloic.lazybot.service.Impl;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import me.aloic.lazybot.service.PermissionService;
import me.aloic.lazybot.command.LazybotSlashCommand;
import me.aloic.lazybot.entity.po.PermissionPO;
import me.aloic.lazybot.osu.dao.mapper.PermissionMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;


@Service
public class PermissionServiceImpl implements PermissionService
{
    private final PermissionMapper permissionMapper;
    private final Cache<PermissionKey, Boolean> permissionCache;

    public PermissionServiceImpl(PermissionMapper permissionMapper,
                                 @Value("${lazybot.permission-cache-seconds:60}") long cacheSeconds)
    {
        this.permissionMapper = permissionMapper;
        this.permissionCache = Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(Duration.ofSeconds(Math.max(1, cacheSeconds)))
                .build();
    }

    @Override
    public void setPermission(String type, long id, LazybotSlashCommand command, int version) {
        String commandName = command.getClass().getSimpleName();
        permissionMapper.insertOrUpdate(new PermissionPO(type,id,commandName,version));
        permissionCache.invalidate(new PermissionKey(type, id, commandName, version));
    }
    @Override
    public Boolean checkPermission(String type, long id, LazybotSlashCommand command, int version)
    {
        PermissionKey key = new PermissionKey(type, id, command.getClass().getSimpleName(), version);
        return permissionCache.get(key, k ->
                permissionMapper.selectByStats(k.type(), k.id(), k.command(), k.version()) == null);
    }

    private String buildKey(String type, long id, String command) {
        return type + ":" + id + ":" + command;
    }


    private record PermissionKey(String type, Long id, String command, int version) { }
}
