# Review summary — SVY-21579: WAR exporter prints "[Fatal Error] :1:1: Premature end of file." on a fresh workspace

**Risk: MODERATE.** The `System.err` filter in `AbstractWorkspaceExporter` matches the English message text anywhere in a line. It also hides the same error for a really empty project file, and it does not hide the noise line when the JVM runs in a non-English locale.

Reviewed: servoy-eclipse `5bbb3e76ec` and `1eb4048b03` (both on `master` and `release`, and in `2026.12_RC1`).

## Manual test plan

**Verifying the fix**
1. Clone a workspace with no `.metadata`.
2. Run `war_export.bat -data <clone> "-verbose -s <solution> ..."` (or `war_export.sh` on Linux).
3. During "Importing existing projects into workspace", no `[Fatal Error] :1:1: Premature end of file.` line is printed, and the WAR is still produced.
4. Run the export a second time on the same workspace. The output is the same, apart from the missing noise line.

**Regression checks**
1. Run the export with a non-English JVM locale (for example `-Duser.language=de` in the exporter's VM arguments). Check whether the noise line, `Vorzeitiges Dateiende.` in German, is still printed.
2. Put an empty `.classpath` in one imported project and run on a fresh workspace. Check whether any message about that file is still shown.
3. Cause a normal export error (for example a solution name that does not exist) and check that its error text is still shown.
4. Run the other exporters that share the code once each: the solution exporter, the mobile exporter, and the Cypress form test runner. Check that they start and finish normally.
5. Check that the exporter exit code still reports failures.

## Possible improvements / follow-ups
- Match only the line the WST listener produces, `[Fatal Error] :1:1:` with no file name, instead of the English text. That fixes both the hidden empty-file error and the non-English locale case.
- Call `flush()` on the filter before `System.err` is restored at `AbstractWorkspaceExporter.java:316`. Otherwise a last line without a newline is lost.
- The unit tests are in the new fragment `com.servoy.eclipse.exporter.solution.tests` (`PrematureEndOfFileFilterStreamTest`). Five tests pass. Two describe the intended behaviour and are `@Disabled` until the match is fixed: `forwardsEmptyFileError` and `dropsLocalizedWstNoiseLine`.

## Proven findings
- The filter hides the error for an empty project file (`[Fatal Error] .classpath:1:1: Premature end of file.`). Proven by a JDK 21 parser run and by `PrematureEndOfFileFilterStreamTest#forwardsEmptyFileError` (disabled, kept).
- With a German JVM locale the noise line is printed anyway. Proven by a JDK 21 parser run with `-Duser.language=de` and by `PrematureEndOfFileFilterStreamTest#dropsLocalizedWstNoiseLine` (disabled, kept).
- A last line without a newline is lost when `System.err` is restored without a flush. Proven by a run with a real `System.setErr` swap. The unit test covers the correct part: the filter holds a partial line until `flush()` and then forwards it (`forwardsPartialLineOnFlush`).
