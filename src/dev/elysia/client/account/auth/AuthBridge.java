package dev.elysia.client.account.auth;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.Consumer;

/**
 * 主程序 ↔ 隔离加载器世界 的反射桥。
 *
 * <p>隔离世界里所有类型（MinecraftAuth / lenni / 新 Gson）与主程序<b>不是同一个 Class</b>，
 * 所以这里：
 * <ul>
 *   <li>不能 import 任何隔离世界的类，全部反射调用；</li>
 *   <li>设备码回调的接口在隔离世界里 → 用 {@link Proxy} 生成；</li>
 *   <li>Consumer 是 JDK 类（bootstrap），两个世界是同一个 Class，直接用匿名实现即可；</li>
 *   <li>隔离 JsonObject 不能传回主程序 Gson → 在隔离层内 toString 成 String 再传回。</li>
 * </ul>
 *
 * <p>调试提示：反射异常包一层 {@link InvocationTargetException}，真异常在 {@code getCause()} 里。
 */
public final class AuthBridge {

    private AuthBridge() { }

    // ============================================================
    //  跨界数据（纯主世界 POJO，只携带 String）
    // ============================================================

    /** 设备码信息（从隔离世界的 MsaDeviceCode 反射读出）。 */
    public static final class DeviceCode {
        public final String userCode;
        public final String verificationUri;
        public final String directUri;

        DeviceCode(String userCode, String verificationUri, String directUri) {
            this.userCode = userCode;
            this.verificationUri = verificationUri;
            this.directUri = directUri;
        }
    }

    /** 登录结果。chainJson 是隔离 Gson 序列化好的整条登录链，直接写盘即可。 */
    public static final class AuthSession {
        public final String name;
        public final String uuid;
        public final String accessToken;
        public final String chainJson;

        AuthSession(String name, String uuid, String accessToken, String chainJson) {
            this.name = name;
            this.uuid = uuid;
            this.accessToken = accessToken;
            this.chainJson = chainJson;
        }
    }

    // ============================================================
    //  隔离加载器（懒加载，全局一份）
    // ============================================================

    private static volatile IsolatedAuthClassLoader loader;

    private static synchronized ClassLoader loader() throws Exception {
        if (loader == null) {
            loader = IsolatedAuthClassLoader.create();
        }
        return loader;
    }

    // ============================================================
    //  登录 / 恢复
    // ============================================================

    /**
     * 设备码登录（阻塞直到用户在浏览器授权 / 超时 / 失败）。
     *
     * @param onDeviceCode 拿到设备码时回调（用户码 + 验证链接），发生在登录线程上
     */
    public static AuthSession deviceCodeLogin(Consumer<DeviceCode> onDeviceCode) throws Exception {
        try {
            return doLogin(onDeviceCode);
        } catch (InvocationTargetException e) {
            // 反射吞了真实异常，解包后重抛，别让外层以为"没反应"
            Throwable c = e.getCause();
            if (c instanceof Exception) throw (Exception) c;
            throw new RuntimeException(c);
        }
    }

    /**
     * 用保存的登录链 JSON 恢复会话（refresh token 换新 token）。
     *
     * @param accountJson 之前由 {@link AuthSession#chainJson} 写盘的字符串
     */
    public static AuthSession restore(String accountJson) throws Exception {
        try {
            return doRestore(accountJson);
        } catch (InvocationTargetException e) {
            Throwable c = e.getCause();
            if (c instanceof Exception) throw (Exception) c;
            throw new RuntimeException(c);
        }
    }

    // ============================================================
    //  内部：全部反射，仅传 JDK 类型与 String
    // ============================================================

    /**
     * MinecraftAuth 默认客户端：connect 5s、连接失败 0 次重试（RetryConfig(0,50)）——
     * 国内访问 login.microsoftonline.com / xsts.auth.xboxlive.com 很容易 connect timed out，
     * 且一次超时就把整条登录链打断（GUI 直接报 SocketTimeoutException）。
     * 这里在 createHttpClient 默认值（请求头 / cookie / 响应重试）基础上，
     * 加大超时并放开连接重试。
     */
    private static Object createHttpClient(ClassLoader l) throws Exception {
        Object client = l.loadClass("net.raphimc.minecraftauth.MinecraftAuth")
                .getMethod("createHttpClient", String.class)
                .invoke(null, "ElysiaClient/1.0");

        Class<?> clientCls = l.loadClass("net.lenni0451.commons.httpclient.HttpClient");
        clientCls.getMethod("setConnectTimeout", int.class).invoke(client, 15000);
        clientCls.getMethod("setReadTimeout", int.class).invoke(client, 30000);

        // RetryConfig(maxConnectRetries, maxResponseRetries)：连接失败重试 3 次
        Class<?> retryCls = l.loadClass("net.lenni0451.commons.httpclient.retry.RetryConfig");
        Object retry = retryCls.getConstructor(int.class, int.class).newInstance(3, 50);
        clientCls.getMethod("setRetryHandler", retryCls).invoke(client, retry);
        return client;
    }

    private static AuthSession doLogin(Consumer<DeviceCode> onDeviceCode) throws Exception {
        ClassLoader l = loader();

        // HttpClient httpClient = createHttpClient("ElysiaClient/1.0")（超时/重试已调优）
        Object httpClient = createHttpClient(l);

        Class<?> httpClientCls = l.loadClass("net.lenni0451.commons.httpclient.HttpClient");
        Class<?> managerCls = l.loadClass("net.raphimc.minecraftauth.java.JavaAuthManager");

        // JavaAuthManager.Builder builder = JavaAuthManager.create(httpClient)
        Object builder = managerCls.getMethod("create", httpClientCls).invoke(null, httpClient);

        // 设备码回调：Consumer 是 JDK 类，两个世界同一个 Class，泛型已擦除，
        // 主世界的匿名实现直接可用（不需要 Proxy）
        Consumer<Object> deviceCodeSink = code -> onDeviceCode.accept(readDeviceCode(code));

        // DeviceCodeMsaAuthService 构造器：new DeviceCodeMsaAuthService(client, config, consumer)
        Class<?> msaConfigCls = l.loadClass("net.raphimc.minecraftauth.msa.model.MsaApplicationConfig");
        Class<?> serviceCls = l.loadClass("net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService");
        Constructor<?> serviceCtor = serviceCls.getConstructor(httpClientCls, msaConfigCls, Consumer.class);

        // MsaAuthServiceSupplier 是隔离世界里的接口，lambda 不能直接赋值，必须 Proxy
        Class<?> supplierItf = l.loadClass("net.raphimc.minecraftauth.msa.service.util.MsaAuthServiceSupplier");
        Object supplier = Proxy.newProxyInstance(l, new Class<?>[]{supplierItf},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return handleObjectMethod(method, args);
                    }
                    // get(HttpClient, MsaApplicationConfig) → DeviceCodeMsaAuthService 实例
                    return serviceCtor.newInstance(args[0], args[1], deviceCodeSink);
                });

        // JavaAuthManager manager = builder.login(supplier)   // 阻塞直到授权完成
        Object manager = builder.getClass().getMethod("login", supplierItf).invoke(builder, supplier);

        return extract(manager, managerCls);
    }

    private static AuthSession doRestore(String accountJson) throws Exception {
        ClassLoader l = loader();

        Object httpClient = createHttpClient(l);

        // JsonObject json = 新版 Gson 的 JsonParser.parseString(accountJson)
        // —— 必须用隔离世界的 Parser（有 parseString），主程序的旧版没有这个方法
        Object jsonElement = l.loadClass("com.google.gson.JsonParser")
                .getMethod("parseString", String.class)
                .invoke(null, accountJson);
        Object jsonObj = jsonElement.getClass().getMethod("getAsJsonObject").invoke(jsonElement);

        Class<?> managerCls = l.loadClass("net.raphimc.minecraftauth.java.JavaAuthManager");
        Object manager = managerCls
                .getMethod("fromJson",
                        l.loadClass("net.lenni0451.commons.httpclient.HttpClient"),
                        l.loadClass("com.google.gson.JsonObject"))
                .invoke(null, httpClient, jsonObj);

        return extract(manager, managerCls);
    }

    /** 从隔离世界的 JavaAuthManager 里读出 token / profile，并序列化登录链。 */
    private static AuthSession extract(Object manager, Class<?> managerCls) throws Exception {
        // getMinecraftToken().getUpToDate().getToken()
        Object tokenHolder = manager.getClass().getMethod("getMinecraftToken").invoke(manager);
        Object token = tokenHolder.getClass().getMethod("getUpToDate").invoke(tokenHolder);
        String accessToken = (String) token.getClass().getMethod("getToken").invoke(token);

        // getMinecraftProfile().getUpToDate().getName() / .getId()
        Object profileHolder = manager.getClass().getMethod("getMinecraftProfile").invoke(manager);
        Object profile = profileHolder.getClass().getMethod("getUpToDate").invoke(profileHolder);
        String name = (String) profile.getClass().getMethod("getName").invoke(profile);
        String uuid = profile.getClass().getMethod("getId").invoke(profile).toString();

        // JavaAuthManager.toJson(manager) → 隔离 JsonObject → toString 成 String 传回
        Object chainJsonObj = managerCls.getMethod("toJson", manager.getClass()).invoke(null, manager);
        String chainJson = chainJsonObj.toString();

        return new AuthSession(name, uuid, accessToken, chainJson);
    }

    /** 读隔离世界的 MsaDeviceCode → 主世界 DeviceCode。 */
    private static DeviceCode readDeviceCode(Object code) throws RuntimeException {
        try {
            return new DeviceCode(
                    (String) code.getClass().getMethod("getUserCode").invoke(code),
                    (String) code.getClass().getMethod("getVerificationUri").invoke(code),
                    (String) code.getClass().getMethod("getDirectVerificationUri").invoke(code));
        } catch (Exception e) {
            throw new RuntimeException("Failed to read MsaDeviceCode", unwrap(e));
        }
    }

    private static Object handleObjectMethod(Method method, Object[] args) {
        switch (method.getName()) {
            case "toString": return "IsolatedAuthSupplierProxy";
            case "hashCode": return System.identityHashCode(method);
            case "equals":   return args != null && args.length == 1 && args[0] == method;
            default:         return null;
        }
    }

    static RuntimeException unwrap(Throwable e) {
        return (e instanceof InvocationTargetException && ((InvocationTargetException) e).getTargetException() != null)
                ? new RuntimeException(((InvocationTargetException) e).getTargetException())
                : new RuntimeException(e);
    }
}
