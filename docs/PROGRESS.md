# Progress

State on 26 December 2026.

| Stage | State |
|---|---|
| 1. The disc, its program and modules identified | Done |
| 2. Functions and system calls mapped | Done |
| 3. Main-processor code translated and built on PC | Done: 3931 of 3938 functions, 7 refused |
| 4-6. PC: starts, first picture, title menu | Done |
| 7. ARM64 build | Done |
| 8-9. Phone: opens, first picture, title menu | Done |
| 10. Phone: a playable room with input | Done |
| 11. Sound, video and saving | Working in play; sound modules still interpreted |
| 12. 30 minutes without a crash | Not measured |

## Problems found and fixed

| Seen | Cause | Fix |
|---|---|---|
| Lanterns blinked and lost their halo | Two render passes in a row into the same target had no barrier between them, and the Mali GPU lost draws | `AttachmentBarrier` in `gs_renderer.cpp`. Replays: 0 of 35 lost with it, 10 of 14 without |
| Heavy in places at 720p, GPU at 99-100% | Fog drawn twice, grass split into about 8000 batches, a pass ended for every palette | Drawn once, 917 batches, 13 passes instead of 66. Replays took 36% less time at 720p |
| 25-39 pictures a second in a corridor | The whole picture was written back about 100 times for each new one, because a read of one page counted as a read of all | Reads and textures are followed page by page: 4-5 times now |
| The picture was gone after leaving the app | The window's surface was lost and never made again | `RemakeSurface` in `vulkan_display.cpp`. Seen working twice on the phone |

The changes were compared with the old renderer by replaying pictures recorded on the phone: the
contents of the PS2's video memory stayed identical in normal mode. Without dual-source blending
the largest difference is 3 of 255.

## Open

- Short dips to 22-39 pictures a second for 2-5 seconds at some full-screen effects. The thread
  that draws is the limit there, not the GPU. The app records such a moment by itself.
- The game was not played to its end, so later places and cutscenes are untested.
- No Snapdragon phone was tested.
- The sound modules still run in an interpreter.
