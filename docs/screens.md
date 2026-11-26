# Screen states

What every screen actually shows today, and where a state cannot happen rather than merely not
being built. Screens that read data use `com.ping.app.ui.UiState`; the screens below use the shared
`ui/components/ScreenStates.kt` composables (`LoadingState`, `EmptyState`, `ErrorState`,
`PermissionDeniedState`) where the table names them. A screen that still draws a state inline says
so below.

`Failed` means a repository read threw. Empty data is `Ready(empty)` or `Ready(null)`, so "nothing
saved yet" and "could not read" never look the same.

| Screen | Loading | Empty | Error | Permission denied |
| --- | --- | --- | --- | --- |
| Home | Spinner until the profile flow emits (`LoadingState`). | `Ready(null)`: onboarding card plus a disabled Share orb with the needs-profile hint. | `profile_load_failed` if the local Room profile read throws; no retry because reopening the screen re-subscribes. | Not applicable: Home asks for no permission. |
| Profile | Spinner until the profile flow emits. | `Ready(null)`: blank form, preview shows the placeholder title. | `profile_load_failed` if the local profile read throws; no retry. | Not applicable. |
| Contacts | Spinner until the combined contacts + query flow emits. | The existing illustration and `empty_contacts`, or `contacts_no_results` when the query filters everything out. | `contacts_load_failed` if the Room contacts read throws; no retry offered because the flow cannot be re-subscribed from the screen. | Not applicable: import/backup use the system file picker, which grants its own access. |
| Contact detail | Spinner until the single read finishes. | `Ready(null)` for an unknown, blank or deleted id: `contact_not_found_title` / `_body` and a Back action. | `contact_load_failed` if the read throws; no retry. | Not applicable. |
| Exchange | Circular progress while `CONNECTING`/`EXCHANGING`; the countdown text covers `SEARCHING`. | Not applicable: a swap has no collection to be empty. A search that finds nobody is `NO_MATCH`, which is the error state below, not an empty result. | `NO_MATCH`/`ERROR` status text with the existing Retry button. | Full `PermissionDeniedState`: Open Settings, Not now (returns). |
| Practice | Not applicable: the screen starts at once and the camera reports live (`gesture_no_hand`, detecting, locked); there is no data read to wait for. | Not applicable for camera state. The saved-gesture list is simply absent when empty; the card's intro explains how to add one. | Partly: a gesture model failure is reported by `GestureCamera.State.ModelError`, but Practice shows it in the camera card as the generic no-hand text today. Recorded as a gap, not claimed as covered. | `PermissionDeniedState` after the runtime ask returns with permissions still missing: Open Settings, or Not now to continue without the camera. |
| Room | `LinearProgressIndicator` while the previous swap is being torn down and the radio is not free yet. | "No files yet" (`room_no_files`) in the room list; notes with none are simply absent. | `DENIED`/`NO_ROOM` are shown by the hero banner's phase text only. The shared `ErrorState` is deliberately not added there: it would repeat the same sentence directly under the banner, and the banner already carries the retry route (leave and reopen the room). | Full `PermissionDeniedState`: Open Settings, Not now (leaves the lock screen). |
| Roll call | No spinner: scanning/connecting is reported by `ConnectionStatusIndicator`, and an open session shows counts as they fill in. | `roll_empty_roster` in an open session with no students and no check-ins. The setup pane shows "0 students" rather than a separate empty message. | No screen-level error state: the roster/session/attendance reads are local Room flows and a failure has no UI today. Recorded as a gap. | `PermissionDeniedState` after the ask returns with permissions still missing: Open Settings, or Not now to keep managing the roster. |

## Notes

- No screen has a remote read: there is no network in this app, so "remote error" is always not
  applicable. The only errors above are local Room reads that throw.
- Exchange and Room keep their own inline loading and error text where it is part of the swap/room
  state machine; only the permission-denied blocks moved to the shared component.
- Roll call's radio and service behaviour is unchanged by the permission state: dismissing it only
  reveals the pane the user could already see.
