# Kuon: findings

About SLUS-21007 only. Addresses are of this version; other regions differ.

- `ALL.BND` holds the game's files, read through FromSoftware's `FSMFSTRM.IRX` (RPC 0x4010). The
  port answers it on the host: `games/kuon/port/overrides.cpp`.
- `sceCdStream` (0x0011C280) is libcdvd's streaming, served by `CDVDSTM.IRX` on the console.
- `scePadSetMainMode` and `scePadSetActAlign` read their answer at another offset than the engine
  writes it, so the game never read a button until both were replaced.
- `FSSD.IRX`, the sound driver, calls the main processor back (server 0x102A) when a sound stream
  starts or ends.
- Models drawn without a texture have a texture address of 0, which is the picture's own first
  page. See "written back" in [docs/PROGRESS.md](../../../docs/PROGRESS.md).
- Seven functions are not translated: they use processor instructions the translator refuses, such
  as `eret` and `tlbwi`.

Controls: Circle held runs, Cross acts, Square and Triangle use the equipped slots, R1 concentrates,
R2 with a slot dismisses a summon, Start pauses, Select opens the menu.
