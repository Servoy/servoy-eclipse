# Spec: SVY-22029 — Move shared servlet/filter registrations into web-fragment.xml files and let the Developer Tomcat read them

## 1. Goal

The servlets and filters that the WAR and the Developer share are declared in three places today: the WAR `web.xml` template, `@WebServlet`/`@WebFilter` annotations, and hand-maintained `IServicesProvider.getAnnotatedClasses()` lists (plus the Developer ROOT `web.xml`). These drift apart. After this change, each shared servlet and filter is declared once, in the `META-INF/web-fragment.xml` of the jar/bundle that owns it. The WAR container reads those fragments as it does now, and the Developer Tomcat reads the same fragments through a new `IBundlesProvider` extension point. The Servoy fragments get `metadata-complete="true"`, so Tomcat skips the web annotation processing for those jars. The main WAR `web.xml` stays without `metadata-complete`, so customers can still add their own annotated classes to a WAR.

This is a refactoring Task. The Jira description is the architect's agreed design; this spec follows it plus the triage recommendation (approach 1 of `docs/SVY-22029-triage.md`).

## 2. Background

### 2.1 Repositories involved

All repositories are siblings under `D:\git\servoy_master\` and open in one Eclipse workspace.

| Repository | Path | Parts touched |
|---|---|---|
| servoy-eclipse-tomcat | `D:\git\servoy_master\servoy-eclipse-tomcat` | bundle `org.apache.tomcat`: `IBundlesProvider`, extension point, fragment reader in `TomcatStartStop`, `Activator` |
| servoy-eclipse | `D:\git\servoy_master\servoy-eclipse` | `com.servoy.eclipse.core` (`IBundlesProvider` implementation), `com.servoy.eclipse.ngclient` `ServicesProvider`, WAR `web.xml` template, tests |
| server | `D:\git\servoy_master\server` | `j2db_server` (fragment, annotations, `ServicesProvider`, `OpenApiGenerator`/`OpenApiServlet`), `j2db_server_test`, `j2db_log4j` fragment |
| servoy-client | `D:\git\servoy_master\servoy-client` | `servoy_ngclient` and `servoy_mcp` (fragments, annotations, `ServiceProvider`), `servoy_ngclient.tests` |
| sablo | `D:\git\servoy_master\sablo\sablo` | fragment `metadata-complete`, `SecurityFilter.init` println |
| build | `D:\git\servoy_master\build` | Developer ROOT `web.xml` (`eclipse_build/build/server/webapps/ROOT/WEB-INF/web.xml`) |
| servoy_test | `D:\git\servoy_master\servoy_test` | test ROOT `web.xml` (`config/server/webapps/ROOT/WEB-INF/web.xml`) |

### 2.2 Current WAR registration

`com.servoy.eclipse.model/src/com/servoy/eclipse/model/war/exporter/resources/web.xml` (servoy-eclipse), marker `servoy web.xml version:8`, contains:

- `<absolute-ordering>`: `j2db_log4j`, `j2db_server`, `log4j`, `sablo`, `servoy_ngclient`, `servoy_mcp` (no `<others/>`).
- listener `com.servoy.j2db.server.servlets.WarClientServletContextListener`.
- filter `SeparateSessionFilter` (`org.sablo.filter.SeparateSessionFilter`, init-param `paths=/rfb/:/websocket/:/solutions/:/solution/:/spec/:/resources/`) on `/*`.
- filter `RootIndexPageFilter` on `/`, `/index.html`, `/index.htm`.
- servlet `servoy_web_services` (`com.servoy.j2db.server.servlets.WebServicesServlet`) on `/servoy-service/*`.

Fragments today: `sablo/sablo/META-INF/web-fragment.xml` declares `SecurityFilter` on `/*`. The fragments of `j2db_server`, `servoy_ngclient`, `servoy_mcp` and `j2db_log4j` contain only `<name>`. None has `metadata-complete`.

Annotated classes in the WAR jars:

| Bundle (repo) | Class | Annotation |
|---|---|---|
| j2db_server (server) | the 18 classes of `AdminApi.SERVLET_CLASSES` | `@WebServlet(AdminApi.PREFIX + "/<x>/*")`, `PREFIX = "/servoy-admin/api"` |
| | `AdminAuthenticationFilter` | `@WebFilter(urlPatterns = PREFIX + "/*", dispatcherTypes = REQUEST)` |
| | `AdminUiServlet` | `@WebServlet(name = "servoy_admin_ui", urlPatterns = "/servoy-admin/*")` |
| | `OpenApiServlet` | `@WebServlet(PREFIX + "/openapi.json")` |
| | `RootIndexPageFilter` | `@WebFilter(urlPatterns = { "/index.html", "/index.htm", "/" })` (also in WAR `web.xml`) |
| servoy_ngclient (servoy-client) | `TusServlet` | `/tus/*` |
| | `ComponentsModuleGenerator` | `/js/servoy-components.js` |
| | `ClientFunctionsServlet` | `/clientfunctions.js` |
| | `MediaResourcesServlet` | `/resources/*` |
| | `NGClientEntryFilter` | `/solutions/*`, `/spec/*`; REQUEST, FORWARD |
| | `SelectNGSolutionFilter` | `/servoy-ngclient/solutions.js`, `/servoy-ngclient`; REQUEST, FORWARD |
| | `AngularIndexPageFilter` | `/solution/*`; REQUEST, FORWARD |
| | `NGLocalesFilter` | `/locales/*`; REQUEST, FORWARD |
| | `NGCachingFilter` | `/wro/*`; REQUEST, FORWARD |
| | `NGClientEndpoint`, `RecordingEndpoint` | `@ServerEndpoint` (stay) |
| servoy_mcp (servoy-client) | `McpServlet` | `/mcp/*` |

`j2db_log4j` registers `LoggingServletContainerInitializer` through `META-INF/services`. It must run before the log4j-web initializer; that is why the absolute-ordering exists.

### 2.3 Current Developer registration

- Developer ROOT `web.xml` (build repo) is `metadata-complete="true"` and maps only `servoy_web_services` (`WebServicesServlet`) on `/servoy-service/*`.
- `org.apache.tomcat.starter.TomcatStartStop` (servoy-eclipse-tomcat) registers, after host start, for each context: servlet instances from `IServicesProvider.getServletInstances`, and from `getAnnotatedClasses` endpoints (`@ServerEndpoint`), filters (`@WebFilter`, name = class name when no `filterName`) and servlets (`@WebServlet`). Nothing reads XML.
- `org.apache.tomcat.Activator` keeps providers and classes in `HashSet`s, so the order of the Developer's annotated `/*` filters is undefined.
- `org.apache.tomcat.OSGIWebappClassLoader.findClass` resolves a class only through an OSGi service registered under the class name. That is why `j2db_server` `com.servoy.j2db.server.main.ServicesProvider.registerServices()` registers `WebServicesServlet` with a `ClassServiceFactory`, for the ROOT `web.xml` entry.
- `com.servoy.eclipse.ngclient.startup.ServicesProvider.registerServices()` (servoy-eclipse) registers `SeparateSessionFilter` as a service. No Developer `web.xml` names it, so it has no effect.
- The Developer registers only the shared ngclient classes `TusServlet`, `ComponentsModuleGenerator`, `NGClientEntryFilter`, `SelectNGSolutionFilter`, `ClientFunctionsServlet` and the endpoints. `MediaResourcesServlet` is replaced by `DeveloperMediaResourcesServlet`; `AngularIndexPageFilter`, `NGLocalesFilter` and `NGCachingFilter` are not registered (the Developer's `IndexPageFilter` in `com.servoy.eclipse.ngclient.ui` serves the TiNG index and locales).
- `SecurityFilter` (sablo) is not registered in the Developer. `SecurityFilter.init` contains `System.err.println("test");` (`sablo/src/main/java/org/sablo/filter/SecurityFilter.java` line 40).
- `com.servoy.eclipse.core` already requires `servoy_ngclient`, `j2db_server`, `servoy_mcp`, `sablo` and `org.apache.tomcat` and contributes `com.servoy.eclipse.core.tomcat.ServiceProvider` to `org.apache.tomcat.serviceprovider`.

### 2.4 Servlet-spec rules this design relies on

- `metadata-complete="true"` on the main `web.xml` turns off annotation scanning **and** fragment processing. It must not be set on the WAR `web.xml`.
- `metadata-complete="true"` on a `web-fragment.xml` only turns off `@WebServlet`/`@WebFilter`/`@WebListener` processing for that jar. The class-file scan still happens for `@HandlesTypes` of `ServletContainerInitializer`s (Tomcat's `WsSci`), so `@ServerEndpoint` keeps working.
- Filters of the main `web.xml` run before fragment filters, which run in fragment order, before annotated filters.
- When the main `web.xml` and a fragment declare the same servlet or filter name, the main `web.xml` wins.

### 2.5 Git history

From the triage report (confirmed, not repeated):

- servoy-eclipse `ced846f948` (2026-12-29): added `j2db_server` to the WAR absolute-ordering and bumped the marker to 8, so that j2db_server's admin API annotations are scanned in the WAR. With this case, that ordering entry is what makes the WAR read the `j2db_server` fragment.
- servoy-eclipse `185eaf2446` / build `0686b8b3` (2026-12-29, SVY-22002): removed `ConfigServlet` from both `web.xml` files, marker stayed 8. Latest change in this area (also the last commit on the WAR `web.xml`).
- servoy-eclipse `1cc772e1f3` (2020-08-09, SVY-15235): added the `SeparateSessionFilter` service registration in `com.servoy.eclipse.ngclient`. Unused since; removed here.
- servoy-eclipse-tomcat `78eb693` (SVY-20536) and `400f53a` (SVY-21173): latest `TomcatStartStop`/`Activator` changes; no change to the registration model.
- No dependency or target-platform change (Tomcat bundle 11.0.27).

## 3. Design

### 3.1 `IBundlesProvider` and extension point (servoy-eclipse-tomcat)

New interface `org.apache.tomcat.starter.IBundlesProvider` in `org.apache.tomcat`:

```java
public interface IBundlesProvider
{
	static final String EXTENSION_ID = "org.apache.tomcat.bundlesprovider";

	/**
	 * @param context the context path that is being configured ("" for ROOT)
	 * @return the bundles whose META-INF/web-fragment.xml must be read for this context, in
	 *         absolute-ordering order; null or empty for none. The bundle is also the class loader
	 *         of the classes that its fragment names (Bundle.loadClass).
	 */
	List<org.osgi.framework.Bundle> getAbsoluteOrderingBundles(String context);
}
```

- New extension point `bundlesprovider` in `org.apache.tomcat/plugin.xml`, schema `schema/bundlesprovider.exsd` next to `serviceprovider.exsd`, with one element `bundlesprovider` (`class` implementing `IBundlesProvider`, `id`). Same shape as `serviceprovider.exsd`.
- `org.osgi.framework` is already imported and `org.apache.tomcat.starter` already exported with `uses:="org.osgi.framework"`. No MANIFEST change needed. The bundle stays free of Servoy dependencies.
- `Activator.start` reads the extensions like `serviceprovider`, but stores providers in a `List` (registration order). New method `List<Bundle> getAbsoluteOrderingBundles(String ctx)` concatenates the results per provider, drops duplicates (keep first), and catches and logs per-provider exceptions in the same style as `getAnnotatedClasses`. With one provider the order is that provider's order; with more providers the order between providers is the extension registry order (documented, not relied on today).

### 3.2 Fragment reader in `TomcatStartStop` (servoy-eclipse-tomcat)

In the `AFTER_START_EVENT` handler, per context, after `sc.filterStop()` and **before** the servlet-instance and annotated-class loops:

1. `List<Bundle> bundles = Activator.getActivator().getAbsoluteOrderingBundles(context.getContextPath())` (try/catch like the other calls).
2. For each bundle, `URL url = bundle.getEntry("META-INF/web-fragment.xml")`. Skip when null.
3. Parse with `org.apache.tomcat.util.descriptor.web.WebXmlParser` into a `WebXml` with `fragment = true`, non-validating (`new WebXmlParser(false, false, true)`), so no schema resolution is needed. Use a `WebXml` per bundle.
4. Register, in document order (`WebXml` keeps filters, filter mappings and servlets in insertion order):
   - **Filters:** for each `FilterDef`: skip with a warning when `sc.findFilterDef(name) != null` (main `web.xml` wins, see 2.4). Otherwise load the class with `bundle.loadClass(filterClass)`, instantiate it, set it on the `FilterDef` (as the current annotation path does), keep its init params, `sc.addFilterDef`.
   - **Filter mappings:** for each `FilterMap` of the fragment whose filter was added in step above, `sc.addFilterMap(map)` (url patterns, servlet names and dispatcher types are already in the parsed `FilterMap`).
   - **Servlets:** for each `ServletDef`: skip with a warning when `sc.findChild(name) != null`. Otherwise `bundle.loadClass`, instantiate, `sc.createWrapper()`, set name, servlet class, servlet instance, init params, and `asyncSupported` when the fragment declares it (`ServletDef.getAsyncSupported()`). `sc.addChild(wrapper)`.
   - **Servlet mappings:** for each entry of `WebXml.getServletMappings()` (pattern → name) whose servlet was added, `wrapper.addMapping(pattern)` / `sc.addServletMappingDecoded(pattern, name)`.
   - **Context params:** `sc.addParameter(name, value)` for each `getContextParams()` entry. No Servoy fragment declares one today; this keeps the reader complete for the design.
   - **Listeners:** skipped (decision from the design discussion). `<load-on-startup>` is not acted on: the context is already started; no shared servlet uses it today. Log at debug when a fragment declares a listener.
5. Each filter/servlet registration is in its own try/catch that prints the bundle, name and exception, so one bad entry does not stop the rest (same style as the existing loops).

Result order in the Developer: fragment filters first (in bundle order), then the annotated Developer-only filters (`ResourceProvider`, `IndexPageFilter`, `EditorContentFilter`, …) in `HashSet` order as today.

The existing `getAnnotatedClasses` / `getServletInstances` paths stay unchanged; Developer-only classes keep using them.

### 3.3 `IBundlesProvider` implementation (servoy-eclipse, `com.servoy.eclipse.core`)

New class `com.servoy.eclipse.core.tomcat.BundlesProvider implements IBundlesProvider`, registered in `com.servoy.eclipse.core/plugin.xml` under `org.apache.tomcat.bundlesprovider` (id `com.servoy.eclipse.core.bundlesprovider`), next to the existing `serviceprovider` contribution.

- For context `""`: returns, in WAR absolute-ordering order without the log4j entries, the bundles of `j2db_server`, `sablo`, `servoy_ngclient`, `servoy_mcp`, looked up with `FrameworkUtil.getBundle(<class of that bundle>.class)`, e.g. `com.servoy.j2db.server.servlets.WebServicesServlet`, `org.sablo.filter.SecurityFilter`, `com.servoy.j2db.server.ngclient.NGClientEntryFilter`, `com.servoy.mcp.McpServlet`. A null bundle (not running in OSGi) is left out.
- For any other context: returns an empty list.
- No new MANIFEST dependencies: core already requires these bundles and `org.apache.tomcat`; `org.osgi.framework` is available through `org.eclipse.core.runtime`. Verify with the compile check.

### 3.4 Fragments (server, servoy-client, sablo)

All five Servoy fragments get `metadata-complete="true"` on `<web-fragment>`. All keep their `<name>`.

**`server/j2db_server/META-INF/web-fragment.xml`** (in document order):

- filter `RootIndexPageFilter` (`com.servoy.j2db.server.servlets.RootIndexPageFilter`), mapping `/`, `/index.html`, `/index.htm`. The name matches the current WAR `web.xml`.
- filter `com.servoy.j2db.server.servlets.admin.AdminAuthenticationFilter`, mapping `/servoy-admin/api/*`, dispatcher `REQUEST`.
- servlet `servoy_web_services` (`WebServicesServlet`), mapping `/servoy-service/*`. The name matches the current WAR and ROOT `web.xml`.
- servlet `servoy_admin_ui` (`AdminUiServlet`), mapping `/servoy-admin/*`.
- servlet `com.servoy.j2db.server.servlets.admin.openapi.OpenApiServlet`, mapping `/servoy-admin/api/openapi.json`.
- one servlet per class of `AdminApi.SERVLET_CLASSES`, named by the fully qualified class name, mapped to the literal `/servoy-admin/api/<x>/*` that the annotation has today (auth, settings, database-servers, plugins, permissions, users, licenses, locks, transactions, clients, client-performance, database-performance, profiles, batch-processors, solutions, log, server, database-queries).

Servlets and filters without an explicit annotation name are named by their fully qualified class name: that is the default name Tomcat gives an annotated class today, so the WAR's names do not change.

**`servoy-client/servoy_ngclient/META-INF/web-fragment.xml`** — only the classes the Developer shares:

- filter `com.servoy.j2db.server.ngclient.NGClientEntryFilter`: `/solutions/*`, `/spec/*`; REQUEST, FORWARD.
- filter `com.servoy.j2db.server.ngclient.SelectNGSolutionFilter`: `/servoy-ngclient/solutions.js`, `/servoy-ngclient`; REQUEST, FORWARD.
- servlet `com.servoy.j2db.server.ngclient.TusServlet`: `/tus/*`.
- servlet `com.servoy.j2db.server.ngclient.ComponentsModuleGenerator`: `/js/servoy-components.js`.
- servlet `com.servoy.j2db.server.ngclient.ClientFunctionsServlet`: `/clientfunctions.js`.

**`servoy-client/servoy_mcp/META-INF/web-fragment.xml`**: servlet `com.servoy.mcp.McpServlet` on `/mcp/*`.

**`sablo/sablo/META-INF/web-fragment.xml`**: unchanged `SecurityFilter` on `/*`, plus `metadata-complete="true"`.

**`server/j2db_log4j/META-INF/web-fragment.xml`**: only `metadata-complete="true"`.

Remove the `@WebServlet`/`@WebFilter` annotations (and their imports) from every class listed above **and** from the four WAR-only ngclient classes (`MediaResourcesServlet`, `AngularIndexPageFilter`, `NGLocalesFilter`, `NGCachingFilter`), because `metadata-complete` would make them dead. Keep `@ServerEndpoint` on `NGClientEndpoint` and `RecordingEndpoint`. Constants used only by the annotations (`OpenApiServlet.MAPPING`, `AdminUiServlet.MAPPING`) stay when other code uses them (`AdminUiServlet.MAPPING_PREFIX`, tests).

`META-INF/` is in `bin.includes` of all four bundles, so `bundle.getEntry` finds the fragment in the workspace and in the built jar.

### 3.5 WAR `web.xml` template (servoy-eclipse, `com.servoy.eclipse.model`)

The template keeps only WAR-runtime-specific registrations:

- the absolute-ordering (unchanged),
- `WarClientServletContextListener`,
- `SeparateSessionFilter` with its `paths` init-param on `/*` (stays first, before `SecurityFilter`),
- the WAR-only ngclient registrations moved from annotations:
  - servlet `com.servoy.j2db.server.ngclient.MediaResourcesServlet` on `/resources/*`,
  - filter `com.servoy.j2db.server.ngclient.AngularIndexPageFilter` on `/solution/*`, REQUEST + FORWARD,
  - filter `com.servoy.j2db.server.ngclient.NGLocalesFilter` on `/locales/*`, REQUEST + FORWARD,
  - filter `com.servoy.j2db.server.ngclient.NGCachingFilter` on `/wro/*`, REQUEST + FORWARD.

`RootIndexPageFilter` and `servoy_web_services` are removed from it (they come from the `j2db_server` fragment). No `metadata-complete` on this file. The marker **stays** `servoy web.xml version:8` (architect decision): version 8 is already new in the 2027.3 release (the previous release has 7), so customers already have to regenerate their `web.xml` for this release.

Filter order in the WAR after the change: `SeparateSessionFilter`, `AngularIndexPageFilter`, `NGLocalesFilter`, `NGCachingFilter` (main `web.xml`), then `RootIndexPageFilter`, `AdminAuthenticationFilter` (j2db_server), `SecurityFilter` (sablo), `NGClientEntryFilter`, `SelectNGSolutionFilter` (servoy_ngclient). The three WAR-only filters now run before `SecurityFilter` instead of after it. `SecurityFilter` only sets the host-header thread-local that `GetHttpSessionConfigurator` reads during the websocket handshake, and the patterns of these filters do not overlap with each other, so the order change has no functional effect. `AdminAuthenticationFilter` moves from after all fragments to before `SecurityFilter`: also no functional effect.

A customer-supplied `web.xml` with marker 7 or older is rejected by `AbstractWarExportModel` (integer equality check, lines 516-537) with "please regenerate the web.xml first". A customer `web.xml` generated from an earlier 2027.3 snapshot with marker 8 is accepted. Because the fragment names match the old main `web.xml` names (`servoy_web_services`, `RootIndexPageFilter`), such a file does not produce duplicate registrations: the main `web.xml` declaration wins. Its missing WAR-only ngclient entries are a snapshot-only concern and accepted.

### 3.6 Developer ROOT `web.xml` (build)

`build/eclipse_build/build/server/webapps/ROOT/WEB-INF/web.xml`: remove the `servoy_web_services` servlet and mapping. Keep the root element with `metadata-complete="true"`, the display name and description. `/servoy-service/*` then comes from the `j2db_server` fragment. An existing Developer install can still have the old ROOT `web.xml` (a p2 update does not replace it). Its `servoy_web_services` entry can no longer load `WebServicesServlet` through `OSGIWebappClassLoader`, because the `ClassServiceFactory` registration is removed (3.7). So the fragment reader handles a name that already exists as follows (3.2): when the existing child is a `Wrapper` whose servlet class equals the fragment's servlet class, the reader sets the instance it loaded through the bundle on that wrapper (`wrapper.setServlet(instance)`), keeps the wrapper's existing mappings, and logs at debug level. Only when the class differs is the fragment entry skipped with a warning. Filters follow the same rule: an existing `FilterDef` with the same filter class gets the bundle-loaded instance. Like this an old ROOT `web.xml` keeps working.

The same applies to `servoy_test/config/server/webapps/ROOT/WEB-INF/web.xml` (servoy_test repo): remove its `servoy_web_services` servlet and mapping too, keeping the root element and its other attributes (architect decision: it is an extract; servoy_test builds WARs with the embedded template that this case changes).

### 3.7 Providers and dead service registrations

- **server**, `com.servoy.j2db.server.main.ServicesProvider`: remove `registerServices()` (the `WebServicesServlet` `ClassServiceFactory` registration becomes dead because the reader loads the class with `bundle.loadClass`) and `getAnnotatedClasses` (everything it returned is now in the fragment). The class then has no members; remove the class and its `org.apache.tomcat.serviceprovider` contribution from `j2db_server/plugin.xml` (architect decision: fully clean up; if `plugin.xml` then has no extensions left, remove the file and its `build.properties` entry too, and drop MANIFEST imports that only the removed class used). Update the `AdminApi` Javadoc that says the Developer registers `SERVLET_CLASSES` "see ServicesProvider": it now points at the fragment.
- **servoy-client**, `com.servoy.mcp.startup.ServiceProvider`: `McpServlet` is its only class; remove the class and its `serviceprovider` contribution from `servoy_mcp/plugin.xml` (same full clean-up: an empty `plugin.xml`, an emptied package and imports only it used go too).
- **servoy-eclipse**, `com.servoy.eclipse.ngclient.startup.ServicesProvider`: remove `registerServices()` (dead `SeparateSessionFilter` registration). `getAnnotatedClasses("")` keeps `DeveloperMediaResourcesServlet`, `ResourceProvider`, `NGClientEndpoint`, `RecordingEndpoint`, and drops `TusServlet`, `ComponentsModuleGenerator`, `NGClientEntryFilter`, `SelectNGSolutionFilter`, `ClientFunctionsServlet`.
- **sablo**: remove `System.err.println("test");` from `SecurityFilter.init` (leave the method empty).

`SecurityFilter` becomes active in the Developer through the sablo fragment. Accepted: `checkOrigin` is disabled in the Developer (`com.servoy.eclipse.core.Activator`, and `CypressFormTestRunner` for headless mode). Remove or update the comment in `CypressFormTestRunner` (around line 452) that says the filter is not set up in the Developer.

### 3.8 `OpenApiGenerator` mapping source (server, `j2db_server`)

`OpenApiGenerator.basePath(Class)` reads `@WebServlet` and throws without it. It gets a mapping source instead:

- `OpenApiGenerator.document(List<Class<? extends AbstractAdminServlet>> servletClasses, Function<Class<?>, Collection<String>> mappings)` and `generate(Function<Class<?>, Collection<String>> mappings)`. `basePath(servletClass, mappings)` keeps today's rule: exactly one pattern, starting with `AdminApi.PREFIX + "/"`, the trailing `/*` removed; otherwise `IllegalStateException`.
- `OpenApiServlet` builds the function from the running container: in `init()` (or lazily in `document()`), from `getServletContext().getServletRegistrations()`, mapping each registration's `getClassName()` to its `getMappings()`. That works in the WAR and in the Developer, because both register the servlets from the same fragment. The document stays cached as today.
- Tests supply their own function: `OpenApiGeneratorTest` uses a map for its test-only servlets (replacing their `@WebServlet` annotations), and the tests of the real servlets use the map parsed from the `j2db_server` fragment (3.9).

### 3.9 Test helper that parses the `j2db_server` fragment (server, `j2db_server_test`)

A shared helper in `j2db_server_test` (e.g. `com.servoy.j2db.server.tests.utils.J2dbServerWebFragment`, following the `<plugin>.tests.utils` convention) parses `j2db_server/META-INF/web-fragment.xml` with the JDK DOM parser and exposes: servlet class → url patterns, filter class → url patterns and dispatcher types, filter order, and the root element's `metadata-complete`. The test project is an Eclipse fragment of its host, so it shares the host's class loader and resources: load the file with `getClass().getClassLoader().getResource("META-INF/web-fragment.xml")` (or `getResources` and pick the one whose `<name>` is the host's, when more than one fragment is on the class path). Verify this in both the Eclipse plain JUnit run and the Maven/Tycho run; only if the resource is not visible in one of them, fall back to the host project's file relative to the working directory (`../j2db_server/META-INF/web-fragment.xml`). These helpers only test the contents of the fragment files; the runtime registration is covered by the integration test (step 27). The same lookup is used for the `servoy_ngclient` fragment test (step 26).

## 4. Implementation plan

Order matters: the Tomcat reader and the Developer provider must exist before annotations are removed, or the Developer loses the registrations.

**servoy-eclipse-tomcat (`org.apache.tomcat`)**

1. Create `src/org/apache/tomcat/starter/IBundlesProvider.java` (3.1).
2. Create `schema/bundlesprovider.exsd`; add `<extension-point id="bundlesprovider" name="Web fragment bundles provider" schema="schema/bundlesprovider.exsd"/>` to `plugin.xml`.
3. `Activator`: read `IBundlesProvider.EXTENSION_ID` extensions into a `List`; add `getAbsoluteOrderingBundles(String ctx)`.
4. `TomcatStartStop`: add the fragment reader (3.2) before the existing loops, in its own private method(s) to keep the listener readable.

**servoy-eclipse**

5. `com.servoy.eclipse.core`: create `com.servoy.eclipse.core.tomcat.BundlesProvider` (3.3) and register it in `plugin.xml`.
6. `com.servoy.eclipse.ngclient`: update `startup.ServicesProvider` (3.7).
7. `com.servoy.eclipse.model`: update the WAR `web.xml` template (3.5), marker stays `version:8`.
8. `com.servoy.eclipse.core` (or wherever it lives): update the `CypressFormTestRunner` comment about `SecurityFilter`.

**server**

9. `j2db_server/META-INF/web-fragment.xml`: full content (3.4), `metadata-complete="true"`.
10. Remove `@WebServlet`/`@WebFilter` from `RootIndexPageFilter`, `AdminAuthenticationFilter`, `AdminUiServlet`, `OpenApiServlet` and the 18 `SERVLET_CLASSES` servlets.
11. `OpenApiGenerator` / `OpenApiServlet`: mapping source (3.8).
12. Remove `com.servoy.j2db.server.main.ServicesProvider` and its `plugin.xml` contribution (3.7); update `AdminApi` Javadoc.
13. `j2db_log4j/META-INF/web-fragment.xml`: `metadata-complete="true"`.

**servoy-client**

14. `servoy_ngclient/META-INF/web-fragment.xml`: the five shared classes (3.4), `metadata-complete="true"`.
15. Remove `@WebServlet`/`@WebFilter` from all nine ngclient servlets/filters (shared five and WAR-only four). Keep `@ServerEndpoint`.
16. `servoy_mcp/META-INF/web-fragment.xml`: `McpServlet`, `metadata-complete="true"`; remove the annotation; remove `com.servoy.mcp.startup.ServiceProvider` and its `plugin.xml` contribution.

**sablo**

17. `sablo/META-INF/web-fragment.xml`: `metadata-complete="true"`.
18. `SecurityFilter.init`: remove the println.

**build**

19. Empty the Developer ROOT `web.xml` (3.6).

**servoy_test**

19a. Remove `servoy_web_services` from `config/server/webapps/ROOT/WEB-INF/web.xml` (3.6).

**Tests**

20. servoy-eclipse `com.servoy.eclipse.model.tests`: `WarExporterPrecompressedWebXmlTest` keeps asserting `version:8`, and additionally asserts that the template contains the four WAR-only ngclient registrations and `SeparateSessionFilter`, and no longer contains `servoy_web_services` or `RootIndexPageFilter`. `AbstractWarExportModelChecksTest` is unchanged (marker 8 stays current).
21. servoy-eclipse `com.servoy.eclipse.ngclient.tests`: `StartupRegistrationTest` — delete `registerServicesRegistersSeparateSessionFilterFactory`; `rootContextReportsDeveloperNGClientClasses` asserts the exact set `{DeveloperMediaResourcesServlet, ResourceProvider, NGClientEndpoint, RecordingEndpoint}`.
22. servoy-eclipse `com.servoy.eclipse.core.tests`: new `com.servoy.eclipse.core.tomcat.BundlesProviderTest` [unit, JUnit 6, Mockito `mockStatic(FrameworkUtil.class)`]: for `""` the four bundles in the order j2db_server, sablo, servoy_ngclient, servoy_mcp; for `"/other"` an empty list; a null bundle is left out.
23. server `j2db_server_test`: add the fragment helper (3.9). Rewrite `AdminApiRegistrationTest` on the fragment: every concrete admin servlet is in `SERVLET_CLASSES` and in the fragment; every listed servlet has exactly one fragment mapping under the literal `/servoy-admin/api/`; the filter is mapped on exactly `/servoy-admin/api/*` with dispatcher `REQUEST` only; every servlet mapping is covered by the filter; no concrete admin servlet carries `@WebServlet` (guard against a re-added dead annotation); the fragment is `metadata-complete`. Keep `filterCovers` and its parameterized test.
24. server `j2db_server_test`: `OpenApiServletTest.theWarMappingIsTheLiteralOpenApiPath_coveredByTheAuthenticationFilter` reads the fragment; the request tests stub `ServletContext.getServletRegistrations()` with the fragment mappings (or the servlet gets the mapping function in a test constructor). `OpenApiGeneratorTest`: test servlets lose `@WebServlet`, the tests pass a map; the real-servlet tests and `OpenApiSnapshotTest` pass the fragment map; the snapshot must not change.
25. server `j2db_server_test`: `ServicesProviderTest` is deleted with the class (or, if the class stays, asserts that it contributes nothing).
26. servoy-client `servoy_ngclient.tests`: new structural test that parses `servoy_ngclient/META-INF/web-fragment.xml`: it is `metadata-complete`, it declares exactly the five shared classes with the patterns and dispatcher types of 3.4, and none of the nine servlet/filter classes carries `@WebServlet`/`@WebFilter`.
27. servoy-eclipse `com.servoy.eclipse.core.integration.tests`: new integration test (package `com.servoy.eclipse.core.tomcat.integration`) against the running Developer Tomcat, port from `ApplicationServerRegistry.get().getWebServerPort()`: `GET /servoy-admin/api/server` without a token answers 401 with `WWW-Authenticate: Bearer` (fragment filter and servlet active); `GET /servoy-service/` is not 404 (`WebServicesServlet` from the fragment, ROOT `web.xml` empty); `GET /clientfunctions.js` answers 200; `GET /mcp/` is not 404.
28. Run per repo: compile check (`getCompilationErrors` with `markProblems`/`sinceMark`), the unit tests above, and the core integration test with `PDEIntegrationTestsBase.launch`.

## 5. Acceptance criteria

- [ ] `IBundlesProvider` and the `org.apache.tomcat.bundlesprovider` extension point exist in `org.apache.tomcat`; the bundle has no new Servoy dependency.
- [ ] `TomcatStartStop` registers filters (with init params and dispatcher types), filter mappings, servlets (with init params and async flag), servlet mappings and context params from the fragments of the provided bundles, loading classes with `bundle.loadClass`; listeners are skipped; fragment filters come before the annotated ones, in bundle order; a name already registered in the context is skipped with a warning.
- [ ] `com.servoy.eclipse.core` provides j2db_server, sablo, servoy_ngclient, servoy_mcp for context `""` and nothing for other contexts.
- [ ] All five Servoy fragments have `metadata-complete="true"`; the j2db_server, servoy_ngclient and servoy_mcp fragments contain the registrations of 3.4 with the names `servoy_web_services` and `RootIndexPageFilter`.
- [ ] No class in j2db_server, servoy_ngclient or servoy_mcp carries `@WebServlet`/`@WebFilter`; `@ServerEndpoint` is unchanged.
- [ ] The WAR `web.xml` template keeps marker `version:8`, has no `metadata-complete`, and contains only the absolute-ordering, `WarClientServletContextListener`, `SeparateSessionFilter` with its paths, `MediaResourcesServlet`, `AngularIndexPageFilter`, `NGLocalesFilter` and `NGCachingFilter` (REQUEST + FORWARD).
- [ ] The Developer ROOT `web.xml` has no servlets and keeps `metadata-complete="true"`; the servoy_test ROOT `web.xml` no longer maps `servoy_web_services`.
- [ ] The `j2db_server` `ServicesProvider` and `servoy_mcp` `ServiceProvider` classes and their `serviceprovider` contributions are removed.
- [ ] The `WebServicesServlet` and `SeparateSessionFilter` `ClassServiceFactory` registrations are gone; `SecurityFilter.init` prints nothing.
- [ ] `OpenApiGenerator` takes its base paths from a mapping source; the generated OpenAPI document (snapshot) is unchanged.
- [ ] Updated and new tests of section 4 pass: model.tests, ngclient.tests, core.tests, j2db_server_test, servoy_ngclient.tests and the core integration test.
- [ ] Manual (Developer): a TiNG solution runs from the Developer (index page, `/resources/*` through `DeveloperMediaResourcesServlet`, locales); the form designer and WPM open; the admin UI `/servoy-admin/` and its API work; MCP answers on `/mcp/`.
- [ ] Manual (WAR): an exported WAR deploys on Tomcat 11; the root index redirect, `/servoy-service/*`, `/solution/<name>/index.html`, `/resources/*`, `/locales/*`, the admin UI and API, `/mcp/*` and the websocket endpoints work; the server log shows no duplicate-registration errors.
- [ ] Manual verification items (open points of the case):
  - `LoggingServletContainerInitializer` (j2db_log4j) does **not** run in the Developer (breakpoint in `onStartup`); it still runs first in the WAR.
  - Developer filter order: `/spec/*` and `/solutions/*` (`NGClientEntryFilter`, now always before `ResourceProvider` and `IndexPageFilter`, which are `/*`) still serve component specs and solution resources for the TiNG client and the designer.

## 6. Out of scope

- Developer-only classes in servoy-eclipse (designer rfb, wpm, firststeps, ngclient.ui `IndexPageFilter`, core `TomcatTesterServlet`, ui `DeveloperNGClientEndpoint`, ngclient `ResourceProvider`/`DeveloperMediaResourcesServlet`): they stay annotated and registered through `getAnnotatedClasses`.
- Making the Developer's annotated filter order deterministic (it stays `HashSet` order).
- `@ServerEndpoint` registration (stays annotation based in both runtimes).
- `metadata-complete` on the WAR `web.xml`.
- Moving `WarClientServletContextListener` or `SeparateSessionFilter` into a fragment.
- Listener support in the Developer fragment reader.
- A test project for `org.apache.tomcat` (servoy-eclipse-tomcat has none); the reader is covered by the core integration test.

## 7. Open questions

| Question | Owner | Status |
|---|---|---|
| Does the host's `META-INF/web-fragment.xml` resolve through the test fragment's class loader in both the Eclipse plain JUnit run and the Tycho run? Expected yes (Eclipse fragment shares the host class loader); verify, fallback in 3.9. | implementer | open |
| `servoy_test` ROOT `web.xml`: empty it too. | architect | decided: yes (3.6) |
| Remove the now-empty `j2db_server` `ServicesProvider` and `servoy_mcp` `ServiceProvider` and their contributions. | architect | decided: remove, full clean-up (3.7) |
| WAR `web.xml` marker: keep 8 (already new in 2027.3, previous release 7). Release note for customer-supplied `web.xml` handled at commit time. | architect | decided: keep 8 |
| `ServletContainerInitializer` not running in the Developer and the Developer filter order for `/spec/*` and `/solutions/*`: verify manually (section 5). | implementer | open |
