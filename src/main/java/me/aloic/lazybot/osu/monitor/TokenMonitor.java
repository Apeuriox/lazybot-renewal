package me.aloic.lazybot.osu.monitor;
import cn.hutool.http.HttpUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import com.alibaba.fastjson2.TypeReference;
import me.aloic.lazybot.exception.LazybotRuntimeException;
import me.aloic.lazybot.osu.dao.entity.dto.lazybot.LazybotWebResult;
import me.aloic.lazybot.osu.dao.entity.dto.oauth.AccessTokenDTO;
import me.aloic.lazybot.util.URLBuildUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
/**
 * 定时刷新token任务，因为所有申请到的token均只有一天的有效期，所以需要在一天内刷新拿到新的token.
 * 使用定时任务，刷新token的同时获取玩家基本信息，每小时刷新一次。
 */
@Component
public class TokenMonitor
{
    private final Integer clientId;
    private final String clientSecret;

    private final Integer lazybotClientId;
    private final String lazybotClientPassword;

    private static final String TOKEN_URL = "https://osu.ppy.sh/oauth/token";

    private final String PLUS_TOKEN_URL;

    private static volatile String lazybotToken;
    private static volatile String token;

    private static final Logger logger = LoggerFactory.getLogger(TokenMonitor.class);

    public TokenMonitor(@Value("${lazybot.client_id}") Integer clientId,
                        @Value("${lazybot.client_secret}") String clientSecret,
                        @Value("${lazybot.plus.client_id}") Integer lazybotClientId,
                        @Value("${lazybot.plus.client_password}") String lazybotClientPassword,
                        @Value("${lazybot.plus.base_url}") String PLUS_TOKEN_URL)
    {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.lazybotClientId = lazybotClientId;
        this.lazybotClientPassword = lazybotClientPassword;
        this.PLUS_TOKEN_URL = PLUS_TOKEN_URL;
    }

    @Scheduled(cron = "0 0 0/12 * * ? ")
    public void refreshClientToken()
    {
        try {
            logger.info("Getting Token for client");
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("client_id", clientId);
            jsonObject.put("client_secret", clientSecret);
            jsonObject.put("grant_type", "client_credentials");
            jsonObject.put("scope", "public");
            Map<String, String > heads = new HashMap<>();
            heads.put("Accept", "application/json");
            heads.put("Content-Type", "application/json;charset=UTF-8");
            AccessTokenDTO tokenDTO = JSON.parseObject(HttpUtil.createPost(TOKEN_URL).addHeaders(heads).body(jsonObject.toString()).execute().body(),
                    AccessTokenDTO.class);
            logger.debug("successfully created client token: {}", tokenDTO.getAccess_token());
            logger.info("successfully created osu client token");
            token= tokenDTO.getAccess_token();
        }
        catch (Exception e) {
            logger.error("{} : {}", e.getClass(), e.getMessage());
            throw new LazybotRuntimeException("刷新osu客户端Token失败");
        }
    }
    @Scheduled(cron = "0 0 0/12 * * ? ")
    public void refreshPPPlusClientToken()
    {
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("clientId", lazybotClientId);
        jsonObject.put("clientSecret", lazybotClientPassword);
        try {
            LazybotWebResult<String> lazybotTokenJSON = JSON.parseObject(
                    HttpUtil.createPost(PLUS_TOKEN_URL+"/auth/token").body(jsonObject.toString()).execute().body(),
                    new TypeReference<LazybotWebResult<String>>() {}
            );
            lazybotToken= lazybotTokenJSON.getData();
            logger.info("Successfully refreshed Lazybot PP+ token");
        }
        catch (Exception e) {
            logger.error("更新PP+验证失败，请检查服务器: {} : {}", e.getClass(), e.getMessage());
//            throw new LazybotRuntimeException("更新PP+验证失败，请检查服务器");
        }
    }
    public static String getLazybotToken() {
        if (lazybotToken == null) {
            throw new IllegalStateException("PP+获取Token未初始化！");
        }
        return lazybotToken;
    }
    public static String getToken() {
        if (token == null) {
            throw new IllegalStateException("令牌尚未获取！");
        }
        return token;
    }


}
