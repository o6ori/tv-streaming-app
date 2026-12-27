# Tests known to fail

The suite has about 16,100 tests. It is run in four parts (data and domain, core, player and settings, the rest of the
UI): one run of everything needs more memory than a 16 GB machine has. These three fail, all in code taken over
unchanged from Nuvio Arc:

| Tests | Why |
| --- | --- |
| `ScoutAddonArtTest`, "TMDB shows first" | Times out waiting for the change to be announced; not looked into yet (Scout is version 3). |
| `LocalhostZeroCopyDataSourceTest.testHttpError404` | Marked in the test itself as a known failure: 404 and 410 are reported as another error. |
| `ParallelRangeProductionWorkloadTest`, "pieces refused together" | Waits a fixed time for three requests to line up; fails in the build container; not looked into yet. |

A web proxy in `JAVA_TOOL_OPTIONS` makes a few network tests fail as well; run the tests without it.

Three tests can fail in a full run and pass when run alone, because they wait a fixed time on a busy machine:
`ThumbnailCopyDebridTest.aCallCancelledWhileItsRequestIsCountedGivesTheSlotBack`, `PausedOutputCheckTest`, "the audio
timestamp is read away from the calling thread" and `HomeWatchedTitlesPipelineTest`, "a row where everything is watched
disappears from Home" (the last one when work of an earlier test ends late). Run them again alone before looking for a cause.

More of the same kind, seen on 2026-12-24 after the build container restarted, in code unchanged since the import:
`ContinueWithoutAccountTest` reads the sign-in state while a background thread may still set it to loading, and
`CopyFirstTest.aLinkNobodyTookIsGivenBack` counts a hand-back that can come a moment later. Both can fail alone too.
Failed once in a full run and passed alone: `CalendarRefresherTest`, `PlayerSettingsDiagnosticsIsolationTest`,
`ParallelRangeChunkLeaseTest`, `HomeContinueWatchingOwnershipTest`, `HomeEnrichmentRetryTest`,
`TraktLibraryServiceDiskCacheTest` (waits one or two seconds of real time).
`SubtitleCredentialScopeTest` (3, the local test server closed its connection), on 2026-12-26.
`PlayerMemoryReporterThreadTest` (reads the thread's name a moment before the coroutine library has put it back), on 2026-12-26.
`SportsViewModelTest` (a different one each time; its background work outlives a test), `RowStepTest` and `RowsWalkTest`
(on a busy machine), on 2026-12-27.
