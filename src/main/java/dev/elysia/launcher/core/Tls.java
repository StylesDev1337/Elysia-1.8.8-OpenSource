package dev.elysia.launcher.core;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

/**
 * 让启动器同时信任 JDK cacerts 与 Windows 系统证书存储（Windows-ROOT）。
 *
 * <p>很多玩家使用 Steam++（Watt Toolkit）等加速器访问 GitHub：它会改写 hosts 把
 * github.com / api.github.com 指向本地反代，并用它安装到 Windows 根证书存储里的
 * CA 签发证书。JDK 默认只信任自己的 cacerts，于是会报
 * {@code PKIX path building failed}，表现为「检测更新连不上 GitHub」。
 * 这里把 Windows-ROOT 里的证书也加入信任链。</p>
 */
public final class Tls {

    private static boolean installed = false;

    private Tls() {
    }

    public static synchronized void installSystemTrust() {
        if (installed) return;
        installed = true;
        try {
            List<X509TrustManager> managers = new ArrayList<>();
            X509TrustManager jdk = defaultManager();
            if (jdk != null) managers.add(jdk);

            if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
                try {
                    KeyStore windowsRoot = KeyStore.getInstance("Windows-ROOT");
                    windowsRoot.load(null, null);
                    TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                    factory.init(windowsRoot);
                    for (TrustManager tm : factory.getTrustManagers()) {
                        if (tm instanceof X509TrustManager) managers.add((X509TrustManager) tm);
                    }
                } catch (Throwable t) {
                    System.err.println("[Launcher] 读取 Windows 证书存储失败（忽略）: " + t);
                }
            }

            if (managers.size() <= 1) return;
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{new CompositeTrustManager(managers)}, null);
            SSLContext.setDefault(context);
        } catch (Throwable t) {
            System.err.println("[Launcher] 初始化系统证书信任失败（忽略）: " + t);
        }
    }

    private static X509TrustManager defaultManager() throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        for (TrustManager tm : factory.getTrustManagers()) {
            if (tm instanceof X509TrustManager) return (X509TrustManager) tm;
        }
        return null;
    }

    /** 任意一个委托信任该证书链即通过；仍然执行完整的证书链与主机名校验。 */
    private static final class CompositeTrustManager implements X509TrustManager {
        private final List<X509TrustManager> delegates;

        CompositeTrustManager(List<X509TrustManager> delegates) {
            this.delegates = delegates;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            CertificateException last = null;
            for (X509TrustManager tm : delegates) {
                try {
                    tm.checkClientTrusted(chain, authType);
                    return;
                } catch (CertificateException e) {
                    last = e;
                }
            }
            throw last != null ? last : new CertificateException("客户端证书不受信任");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            CertificateException last = null;
            for (X509TrustManager tm : delegates) {
                try {
                    tm.checkServerTrusted(chain, authType);
                    return;
                } catch (CertificateException e) {
                    last = e;
                }
            }
            throw last != null ? last : new CertificateException("服务器证书不受信任");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> all = new ArrayList<>();
            for (X509TrustManager tm : delegates) {
                try {
                    for (X509Certificate c : tm.getAcceptedIssuers()) {
                        if (!all.contains(c)) all.add(c);
                    }
                } catch (Throwable ignored) {
                }
            }
            return all.toArray(new X509Certificate[0]);
        }
    }
}
