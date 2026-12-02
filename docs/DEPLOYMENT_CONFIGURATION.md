# StudyPal deployment configuration

`DatabaseConfig` and `AiConfig` resolve each setting in this order.

1. Nonblank JVM system property.
2. Nonblank environment variable.
3. Nonblank entry in the explicitly selected external properties file.

Set `-Dstudypal.config=/absolute/path/studypal-local.properties` on the JVM that runs StudyPal, or set `STUDYPAL_CONFIG` to that file path. The JVM path setting takes precedence. With no path selected, file settings are absent. An unreadable or malformed selected file produces a sanitized configuration error. Keep the file outside the packaged application and restrict its filesystem access. For local development, copy the tracked [placeholder template](../src/main/resources/studypal-local.properties.example) to `studypal-local.properties` at the checkout root and select that copy. Java properties files use the `Properties.load(InputStream)` encoding and escaping conventions.

| JVM or file setting | Environment variable | Purpose |
| --- | --- | --- |
| `studypal.db.url` | `STUDYPAL_DB_URL` | Required single-server MySQL JDBC URL with a database name. |
| `studypal.db.user` | `STUDYPAL_DB_USER` | Required database login name. |
| `studypal.db.password` | `STUDYPAL_DB_PASSWORD` | Database password. An absent setting means an empty password. |
| `studypal.ai.apiUrl` | `STUDYPAL_AI_API_URL` | Optional AI endpoint. |
| `studypal.ai.apiKey` | `STUDYPAL_AI_API_KEY` | Provider credential for AI planning. |
| `studypal.ai.model` | `STUDYPAL_AI_MODEL` | Model for AI planning. |

Supply database credentials through the separate user and password settings. AI settings are evaluated on the first planning request. Standard account and coursework operations are available with no configured AI provider. Additional AI settings are documented in [Password security and AI](PASSWORD_SECURITY_AND_AI.md#ai-configuration).

## HTTPS and reverse proxy

For direct TLS, use a Tomcat TLS connector with a certificate and key for the public hostname. Leave `studypal.web.allowLocalHttp` unset. Browsers should reach the application at `https://studypal.example.org/studypal/` when the WAR uses its default name. Set any HTTP-to-HTTPS redirect at the front end. The application rejects insecure requests with HTTP 403. [Tomcat TLS configuration](https://tomcat.apache.org/tomcat-10.1-doc/ssl-howto.html)

For TLS termination at a reverse proxy on the same host, use a loopback-only connector dedicated to requests from the HTTPS virtual host. Restrict backend access to the proxy's trust boundary and remove any public connector that can reach this application over plain HTTP. Keep the context path the same at the edge and at Tomcat. The fixed connector settings determine scheme, host, and port independently of client headers. [Tomcat HTTP connector reference](https://tomcat.apache.org/tomcat-10.1-doc/config/http.html)

```xml
<!-- In the Tomcat Service used by the trusted HTTPS proxy -->
<Connector address="127.0.0.1" port="8080" protocol="HTTP/1.1"
           scheme="https" secure="true" proxyName="studypal.example.org" proxyPort="443"
           URIEncoding="UTF-8" />
<!-- In the Host served only by that connector -->
<Valve className="org.apache.catalina.valves.RemoteIpValve"
       internalProxies="127\.0\.0\.1" remoteIpHeader="X-StudyPal-Client-IP"
       protocolHeader="" />
<Valve className="org.apache.catalina.valves.ErrorReportValve"
       showReport="false" showServerInfo="false" />
```

Have the proxy overwrite the dedicated client IP header using the immediate client's address. For a separate proxy host, use its exact trusted address in the valve and enforce the corresponding network restriction. The application uses Tomcat's effective remote address for per-source throttling. Without the valve, clients behind the same proxy share its login budget. [Tomcat valve reference](https://tomcat.apache.org/tomcat-10.1-doc/config/valve.html)

Example NGINX location inside the TLS virtual host for the configured hostname. Configure certificate validation and HSTS at the HTTPS edge once the site is HTTPS-only. Direct port 80 to the canonical HTTPS host and keep the original request path.

```nginx
location /studypal {
    add_header Strict-Transport-Security "max-age=31536000" always;
    proxy_pass http://127.0.0.1:8080;
    proxy_set_header Host studypal.example.org;
    proxy_set_header X-StudyPal-Client-IP $remote_addr;
    proxy_set_header Forwarded "";
    proxy_set_header X-Forwarded-For "";
    proxy_set_header X-Forwarded-Proto "";
    proxy_set_header X-Forwarded-Host "";
    proxy_set_header X-Forwarded-Port "";
    proxy_set_header X-Forwarded-Prefix "";
}
```

The location preserves the URI and leaves relative application redirects usable. Apply any deployment-wide limits at the proxy. Configure logs to exclude request bodies, query strings, cookies, and authorization headers. Set `org.apache.tomcat.util.http.Parameters.level = WARNING` in Tomcat's `conf/logging.properties` to suppress container diagnostics that may otherwise include malformed form field content. [NGINX proxy directives](https://nginx.org/en/docs/http/ngx_http_proxy_module.html)

The local release harness used Tomcat production cookie settings, real TLS with a disposable certificate, and a loopback reverse proxy. A production hostname, certificate chain, network boundary, and edge configuration require their own deployment verification.

## Package verification

Run `mvn clean package` with Java 21. The Maven resource copy, WAR source copy, and final WAR exclude StudyPal environment-specific properties, local properties and YAML, `.env` files, secret and credential properties, JSON and YAML, and files under `secrets`, `credentials`, and `config/environments` directories. Keep private configuration outside source trees even when it uses one of these names. The placeholder template stays packaged alongside the standard application resources. [Maven WAR exclusions](https://maven.apache.org/plugins/maven-war-plugin/war-mojo.html#packagingExcludes)

Use `jar tf target/studypal.war` to inspect the packaged paths. `DeploymentConfigurationChecks` also opens the WAR directly and checks that protected configuration paths are absent and standard resources are present. Its child JVMs exercise system properties, environment variables, external files, precedence, optional AI, and redacted failures using synthetic settings.

The final Java 21 build excluded the ignored local configuration. Direct WAR inspection confirmed that the example contains empty credential fields. Deployment checks exercise synthetic configuration and diagnostic redaction.

## Git and earlier artifact audit

- The earlier audit found a local WAR containing `WEB-INF/classes/studypal-local.properties`, identical to the ignored `../src/main/resources/studypal-local.properties`. That audit found a nonplaceholder AI key. The current local file and available older WAR copies have empty AI key fields. The available older WAR copies still contain local database configuration. The repository owner must revoke and replace the previously exposed AI key and rotate any real database credential distributed with those artifacts. Distribution is unverified.
- Git history contains the placeholder configuration template at `2e9d0a6`. The ignored local configuration file did not appear in the reachable history or index.
- Commit `c128258` contains a hard-coded database password in `src/main/java/com/studypal/util/DBUtil.java`. The repository owner must rotate any database credential that used that literal. Its deployment use is unverified.
- The legacy `src/main/webapp/admin-users.jsp` contains a hard-coded reset value in a hidden field, introduced in `120895d`. The JSP and reset route were retired in the Web migration. Treat the value as exposed wherever it was reused.
