# Triage Report — SVY-22029

**Subject:** Move shared servlet/filter registrations into web-fragment.xml files and let the Developer Tomcat read them

**Verdict:** PROCEED

## Reported problem
This is a refactoring Task written by the architect after a design discussion, not a bug report. Today the servlets and filters that the WAR and the Developer share are declared in three places that can drift apart:

- the WAR `web.xml` template (`com.servoy.eclipse.model/src/com/servoy/eclipse/model/war/exporter/resources/web.xml`, marker `version:8`),
- `@WebServlet`/`@WebFilter` annotations on the classes in `j2db_server`, `servoy_ngclient` and `servoy_mcp`,
- hand-maintained `IServicesProvider.getAnnotatedClasses()` lists per bundle, plus the Developer ROOT `web.xml` in the build repo (`build/eclipse_build/build/server/webapps/ROOT/WEB-INF/web.xml`, which only maps `WebServicesServlet`).

The case proposes one source of truth: each jar's `META-INF/web-fragment.xml` (with `metadata-complete="true"`), read by the WAR container and, through a new `IBundlesProvider` extension point, by the Developer Tomcat (`TomcatStartStop`).

## Root-cause assessment
I checked the current state against the code in all six repositories. The description of the current situation is accurate:

- `TomcatStartStop` (servoy-eclipse-tomcat, `org.apache.tomcat.starter`) registers filters only from `@WebFilter` on classes returned by `getAnnotatedClasses`, servlets from `@WebServlet` or `getServletInstances`, and endpoints from `@ServerEndpoint`. Nothing reads XML. `Activator` collects providers and classes in `HashSet`s, so the order of the Developer's annotated `/*` filters is undefined today.
- `OSGIWebappClassLoader.findClass` resolves a class only through an OSGi service registered under the class name. That is why `j2db_server`'s `ServicesProvider.registerServices()` registers `WebServicesServlet`, for the ROOT `web.xml` entry.
- The fragments of `j2db_server`, `servoy_ngclient`, `servoy_mcp` and `j2db_log4j` contain only `<name>`. The `sablo` fragment declares `SecurityFilter` on `/*`. None has `metadata-complete`.
- `com.servoy.eclipse.ngclient` `ServicesProvider.registerServices()` registers `SeparateSessionFilter` as a service (added in commit `1cc772e1f3`, SVY-15235, 2020). No Developer `web.xml` names it, so the registration has no effect today.
- `SecurityFilter.init` contains `System.err.println("test");` (sablo, `org/sablo/filter/SecurityFilter.java` line 40). `SecurityFilter.getCurrentHostHeader()` is read only by `GetHttpSessionConfigurator` for the origin check. The comment in `CypressFormTestRunner` (line 452) confirms that the filter is not set up in the Developer.
- `com.servoy.eclipse.core` already requires `servoy_ngclient`, `j2db_server`, `servoy_mcp`, `sablo` and `org.apache.tomcat`, so it can host the `IBundlesProvider` implementation without new dependencies.
- The `META-INF/` folder is in `bin.includes` of all four bundles, so `bundle.getEntry("META-INF/web-fragment.xml")` finds the fragment both in the workspace and in the built jar.
- `j2db_log4j` registers `com.servoy.j2db.log4j.LoggingServletContainerInitializer` through `META-INF/services`. `OSGIWebappClassLoader` does not override `getResources`/`findResources`, so the bundle's service file is not visible to the webapp class loader. That supports the case's expectation that the initializer does not run in the Developer. It is still worth checking at runtime, as the case says.

### Gap found: the Developer would get WAR-only ngclient registrations
The design moves *all* servlets and filters of `servoy_ngclient` into its fragment, and the Developer then reads that fragment. The Developer does not register all of them today on purpose. `com.servoy.eclipse.ngclient` `ServicesProvider` registers only `TusServlet`, `ComponentsModuleGenerator`, `NGClientEntryFilter`, `SelectNGSolutionFilter`, `ClientFunctionsServlet` and the two endpoints from `servoy_ngclient`. The other four are replaced or not used in the Developer:

| Class (servoy_ngclient) | Mapping | Developer today | Effect if the Developer reads them from the fragment |
|---|---|---|---|
| `MediaResourcesServlet` | `/resources/*` | replaced by `DeveloperMediaResourcesServlet` (`@WebServlet("/resources/*")`, adds the debug-client lookup) | Two servlets on the same pattern. When mappings are added in code, the last `addMapping` wins, so the result depends on registration order. With "fragments first, then annotated" the Developer subclass wins, but only because of that order. |
| `AngularIndexPageFilter` | `/solution/*` | not registered; `IndexPageFilter` (`/*`, ngclient.ui) serves the TiNG index from the solution's `dist/app/browser` | **Breaks the Developer.** Fragment filters run first. `AngularIndexPageFilter.init` reads `WEB-INF/angular-index.html`, which the Developer ROOT webapp does not have. For `/solution/<name>/index.html`, `doFilter` then writes "No NGClient2 resources exported" and returns before `IndexPageFilter` runs. It also runs the login, OAuth and maintenance handling that `IndexPageFilter` does in its own way (form preview bypass, "build running" page). |
| `NGLocalesFilter` | `/locales/*` | not registered; `IndexPageFilter` has its own locale fallback over `dist` | Low risk: it reads from the servlet context, finds nothing in the Developer and passes the request on. Still a filter that does nothing useful there. |
| `NGCachingFilter` | `/wro/*` | not registered | Harmless (no `SVYGRP` attribute in the Developer), but unused. |

The case lists these classes under "annotated classes in the WAR jars" and then says to move "the servlets and filters of ... servoy_ngclient" into the fragment, without saying how these four are handled. As written, the refactoring would break running a TiNG client from the Developer.

### Other points the case does not mention
- **`j2db_server` `registerServices()`**: after the change the Developer loads `WebServicesServlet` with `bundle.loadClass` from the fragment. The `ClassServiceFactory` registration of `WebServicesServlet` in `com.servoy.j2db.server.main.ServicesProvider` is then dead code, just like the `SeparateSessionFilter` one. It can be dropped in the same change.
- **Names in the fragment**: keep the names `servoy_web_services` and `RootIndexPageFilter` from the current WAR `web.xml`. Under the servlet spec, when the main `web.xml` and a fragment declare the same servlet or filter name, the main `web.xml` wins. Customers can pass their own `web.xml` (`AbstractWarExportModel` checks the version marker). The version bump makes them regenerate it anyway, but matching names keep an old file from producing duplicate registrations.
- **Version marker**: `AbstractWarExportModel` (lines 516-537) only compares the integer after `servoy web.xml version:` in a user-supplied `web.xml` with the template's value, and rejects a mismatch with "please regenerate the web.xml first". Bumping to 9 is the correct trigger. `WarExporterPrecompressedWebXmlTest` (asserts `version:8`) and `AbstractWarExportModelChecksTest` (writes `version:8` as "current") must be updated with it.
- **Filter order in the WAR**: `RootIndexPageFilter` moves from the main `web.xml` to the `j2db_server` fragment. In the absolute-ordering, `j2db_server` comes before `sablo`, so it still runs before `SecurityFilter`. `AdminAuthenticationFilter` moves from the annotated filters (after all fragments) to before `SecurityFilter`. `SecurityFilter` only sets a thread-local for the websocket origin check, so this order change has no functional effect.
- **Async support**: `TomcatStartStop` calls `setAsyncSupported(true)` only for `getServletInstances`. No moved class uses `asyncSupported` today, so the fragment reader only has to copy `<async-supported>` if a fragment declares it.
- **Parser availability**: `org.apache.tomcat.util.descriptor.web.WebXmlParser` and `WebXml` are in `lib/tomcat-util-scan.jar`/`tomcat-util.jar` on the `org.apache.tomcat` bundle class path, so `TomcatStartStop` can use them without new exports. The bundle has its own `DigesterFactory` copy that resolves the schemas from `resources/`. Use non-validating parsing, or check that the `web-fragment_6_0.xsd` resolution works through that copy.
- **Tests that read the old mechanisms**: `AdminApiRegistrationTest`, `OpenApiServletTest`, `OpenApiGeneratorTest` (and `OpenApiGenerator.basePath`, which throws without `@WebServlet`), `ServicesProviderTest` (server), `StartupRegistrationTest` (`registerServicesRegistersSeparateSessionFilterFactory`, com.servoy.eclipse.ngclient.tests). `OpenApiGeneratorTest` uses test-only `@WebServlet` classes, so `basePath` needs a lookup source that tests can supply (for example a map from class to pattern built from the parsed fragment).

## Ticket premise check
The goal and the approach hold up:

- The `metadata-complete` findings are correct. On the main `web.xml` it also turns off fragment processing, so the WAR `web.xml` must stay without it. On a fragment it only turns off that jar's `@WebServlet`/`@WebFilter`/`@WebListener`. `@ServerEndpoint` is handled by the websocket `ServletContainerInitializer` (`WsSci`) through `@HandlesTypes`, so it keeps working, and the class-file scan stays.
- Keeping `SeparateSessionFilter` in the main WAR `web.xml` keeps it first, before `SecurityFilter`. Its `paths` value is WAR-specific.
- The extension point keeps `org.apache.tomcat` independent of Servoy bundles, which matches the existing `serviceprovider` and `tomcatstartedlistener` extension points.
- Activating `SecurityFilter` in the Developer is safe: `com.servoy.eclipse.core.Activator` disables the origin check, and `CypressFormTestRunner` does the same for headless mode.

One part needs adjusting. "Move the servlets and filters of servoy_ngclient into the fragment" holds only for the classes the Developer shares. `MediaResourcesServlet`, `AngularIndexPageFilter`, `NGLocalesFilter` and `NGCachingFilter` are WAR-only (see the table above). By the case's own rule ("WAR web.xml keeps only WAR-runtime-specific things"), they belong in the WAR `web.xml`, not in the fragment the Developer reads.

## Approaches considered
1. **As designed, with the four WAR-only ngclient classes moved to the WAR `web.xml`** (`MediaResourcesServlet`, `AngularIndexPageFilter`, `NGLocalesFilter`, `NGCachingFilter`, with their dispatcher types REQUEST and FORWARD). Remove their annotations too, because the fragment's `metadata-complete` would turn them off anyway.
   - Pros: the fragment holds exactly what both runtimes share. The Developer behaves as it does today, and the `/resources/*` result no longer depends on order. Applies the case's own rule.
   - Cons: the WAR `web.xml` gets bigger again, and the ngclient WAR registrations live in servoy-eclipse instead of servoy-client.
2. **As designed, all ngclient classes in the fragment, and the Developer excludes some.** For example, `IBundlesProvider` or `TomcatStartStop` gets an exclusion list of class or filter names, or `IndexPageFilter`/`DeveloperMediaResourcesServlet` are made to win.
   - Pros: all WAR registrations stay next to their code.
   - Cons: brings back a hand-maintained Developer list (the drift this case wants to remove) and adds API to the Tomcat bundle. `AngularIndexPageFilter` would have to be excluded anyway.
3. **Two fragments per jar**: not possible. A jar has exactly one `META-INF/web-fragment.xml`. A separate WAR-only jar for these four classes would be a much larger restructuring.
4. **No code change.**
   - Pros: no risk.
   - Cons: the three-way duplication stays, `WebServicesServlet` stays in two `web.xml` files, `SecurityFilter` stays missing in the Developer, and the dead `SeparateSessionFilter` registration and the `println` stay. The architect has asked for the change, so this is not a real option.

## Recommendation
PROCEED with approach 1: the case's design, with these changes and additions:

1. Put only the shared `servoy_ngclient` classes in its fragment: `TusServlet`, `ComponentsModuleGenerator`, `ClientFunctionsServlet`, `NGClientEntryFilter`, `SelectNGSolutionFilter`. Put `MediaResourcesServlet`, `AngularIndexPageFilter`, `NGLocalesFilter` and `NGCachingFilter` in the WAR `web.xml`. Without this, a TiNG client started from the Developer shows "No NGClient2 resources exported".
2. In the fragments, keep the names `servoy_web_services` and `RootIndexPageFilter` from the current WAR `web.xml`.
3. Also drop the `WebServicesServlet` `ClassServiceFactory` registration in `j2db_server` `ServicesProvider.registerServices()`, next to the `SeparateSessionFilter` one in `com.servoy.eclipse.ngclient`.
4. Bump the marker to `version:9` and update `WarExporterPrecompressedWebXmlTest` and `AbstractWarExportModelChecksTest`.
5. Give `OpenApiGenerator.basePath` a mapping source that both the parsed `j2db_server` fragment and the test servlets in `OpenApiGeneratorTest` can supply.
6. Open points from the case:
   - **ServletContainerInitializer in the Developer**: the code supports "not run" (`OSGIWebappClassLoader` does not expose bundle resources). Confirm it at runtime, for example with a breakpoint in `LoggingServletContainerInitializer.onStartup`.
   - **Developer filter order**: fragment filters first, then the annotated Developer `/*` filters. This is acceptable once `AngularIndexPageFilter` stays out of the fragment. `NGClientEntryFilter` (`/solutions/*`, `/spec/*`) and `SelectNGSolutionFilter` already run in the Developer today, before or after `ResourceProvider`/`IndexPageFilter` in `HashSet` order. Check `/spec/*` and `/solutions/*` manually, because their order relative to `ResourceProvider` (`/*`) becomes fixed instead of arbitrary.
   - **Version marker**: the marker is only an integer equality check in `AbstractWarExportModel`. Bumping it is correct.

The alternative is approach 2, if the architect prefers all WAR registrations of servoy_ngclient next to their code over a Developer that needs no exclusion list.

## Git history findings
- servoy-eclipse `ced846f948` (2026-12-29, J. Compagner): added `j2db_server` to the WAR absolute-ordering and bumped the marker to 8, so that j2db_server's annotations (admin API) are scanned in the WAR. With this case, that ordering entry becomes the means by which the `j2db_server` fragment is read.
- servoy-eclipse `185eaf2446` / build `0686b8b3` (2026-12-29, SVY-22002): removed `ConfigServlet` from both `web.xml` files and kept the marker at 8. This is the latest change in the same area; SVY-22029 continues it.
- servoy-eclipse `1cc772e1f3` (2020-08-09, SVY-15235): added the `SeparateSessionFilter` service registration in `com.servoy.eclipse.ngclient`. No Developer `web.xml` has used it since, so it can be removed.
- servoy-eclipse-tomcat `78eb693` (SVY-20536, MCP in the Developer Tomcat) and `400f53a` (SVY-21173, try/catch per provider): the latest changes to `TomcatStartStop`/`Activator`. No change in the ordering or registration model.
- No dependency or target-platform change is involved (Tomcat bundle 11.0.27).
