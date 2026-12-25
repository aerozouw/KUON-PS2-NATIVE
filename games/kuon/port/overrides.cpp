/*
 * Kuon's host implementations of guest functions.
 *
 * An override replaces the translated function at its address: the way a port
 * redirects code that drives hardware the host provides differently, and the
 * way the PC features hook in (a settings menu in the game's own menus,
 * widescreen, the mouse's targets). Register them here with
 * ps2host::Override(address, function, "why"); the original stays callable as
 * F_<ADDRESS>(c). See the engine's docs/PORTING.md and the ps2-port skill.
 *
 * Override as little as possible: the game's own code is the point.
 */

#include <cstdlib>
#include <cstdio>
#include <cstring>
#include <deque>
#include <vector>

#include "ps2host/disc.h"
#include "ps2host/host.h"
#include "ps2host/iop_vm.h"
#include "ps2host/memory.h"
#include "ps2host/run.h"

namespace {
// scePcStart(control, count0, count1): starts the EE's performance counters with
// mtc0/mtpc, which the translator refuses. Only the SDK's own profiling reads them.
void PerformanceCountersStart(lifted::Context&) {}

// sceCdStream(lsn, sectors, buffer, command, mode): libcdvd's streaming, which CDVDSTM.IRX
// serves on the console through N-command 9 and the engine answers with zeros. The
// commands are the ones libcdvd's sceCdSt* wrappers pass (0x0011BF08..0x0011C238).
// EXPERIMENTAL: reads finish at once, with no drive speed; the ring buffer is not modelled.
// Returns sectors read in the low half and an error in the high half for a read.
void CdStream(lifted::Context& c) {
    static u32 position = 0, ring = 0;
    const u32 lsn = u32(c.r[4]), sectors = u32(c.r[5]), buffer = u32(c.r[6]), command = u32(c.r[7]);
    u32 result = 1;
    switch (command) {
        case 1: case 4: case 9: position = lsn; break;       // start, seek, seekF
        case 2: {                                            // read
            std::vector<u8> bytes(std::size_t(sectors) * 2048);
            if (ps2host::GuestDisc().IsOpen() && ps2host::GuestDisc().Read(position, sectors, bytes.data())) {
                ps2host::GuestMemory().WriteBytes(buffer & 0x1FFFFFFFu, bytes.data(), bytes.size());
                position += sectors;
                result = sectors & 0xFFFFu;
            } else {
                result = 0x30u << 16;                        // SCECdErREAD, no sectors
            }
            break;
        }
        case 5: ring = lsn; break;                           // init(ring sectors, banks, IOP buffer)
        case 6: result = ring; break;                        // sectors ready
        default: break;                                      // stop, pause, resume
    }
    c.r[2] = u64(s64(s32(result)));
}

// scePadSetMainMode / scePadSetActAlign: this libpad reads the answer of padman commands 6
// and 8 at +0x14, the engine puts it at +0xC, so the game's pad state machine (0x00146BA0)
// stayed in state 0xC8 and never read a button. No vibration: the settings are dropped.
void PadCommandDone(lifted::Context& c) { c.r[2] = 1; }

// FSMFSTRM.IRX (RPC 0x4010), FromSoftware's file streaming, replaced on the host: the game
// loads every file of ALL.BND through it. What the EE side asks (procedure: arguments):
//   0x1000   {bytes}: make a stream; answers its handle (0x0019F420)
//   0x4000   {handle, sector, bytes, mode}: attach a file (0x001A08E0)
//   0x100000 {handle, EE address, bytes}: read the next block (0x001A0610)
// and the module calls back the EE's server 0x4020, whose thread runs mstrm_EndReading
// (0x0019ED70). Here that thread sleeps until a read is done and then calls it.
// EXPERIMENTAL: reads take no time; pause, close and errors are not modelled.
struct FileStream {
    u32 sector = 0, size = 0, position = 0;
    u32 loop_start = 0, loop_end = 0;     // sound streams only (FsMFStrm 20); no loop when end is 0
    s32 loops = 0;                        // passes left, -1 for ever
};
FileStream g_streams[8];
u32 g_stream_count = 0, g_end_thread = 0;
std::deque<u32> g_ended;

u32 Word(const std::vector<u8>& d, std::size_t at) {
    u32 v = 0;
    if (at + 4 <= d.size()) std::memcpy(&v, d.data() + at, 4);
    return v;
}

std::vector<u8> FileStreamServer(u32 procedure, const std::vector<u8>& d) {
    u32 result = 0;
    if (procedure == 0x1000) {
        result = g_stream_count < 8 ? g_stream_count++ : 0xFFFFFFFFu;
    } else if (procedure == 0x4000 && Word(d, 0) < 8) {
        g_streams[Word(d, 0)] = {Word(d, 4), Word(d, 8), 0};
        std::fprintf(stderr, "[fsmfstrm] stream %u: sector %u, %u bytes\n", Word(d, 0), Word(d, 4), Word(d, 8));
        result = 1;
    }
    std::vector<u8> answer(16, 0);
    std::memcpy(answer.data(), &result, 4);
    return answer;
}

// The functions of FSMFSTRM's library that FSSDIVAG.IRX (sound streams) imports, over the
// same streams, as the module's own code does them (reports/fsmfstrm.c). The module's
// ring buffer is not modelled: whatever the file still has, up to kStreamRing, is ready.
constexpr u32 kStreamRing = 0x20000;

u32 StreamReady(const FileStream& f) {
    if (f.loop_end && f.loops) return kStreamRing;
    return std::min(kStreamRing, f.size > f.position ? f.size - f.position : 0u);
}

// Copies (or, with no target, skips) the next bytes, going round the loop.
u32 StreamTake(FileStream& f, u8* to, u32 size) {
    size = std::min(size, StreamReady(f));
    u8 sector[2048];
    for (u32 done = 0; done < size;) {
        if (f.loop_end && f.loops && f.position >= f.loop_end) {
            f.position = f.loop_start;
            if (f.loops > 0) --f.loops;
        }
        const u32 skip = f.position % 2048, part = std::min(size - done, 2048 - skip);
        if (to) {
            if (!ps2host::GuestDisc().Read(f.sector + f.position / 2048, 1, sector)) return done;
            std::memcpy(to + done, sector + skip, part);
        }
        f.position += part;
        done += part;
    }
    return size;
}

void RegisterStreamLibrary() {
    using ps2host::iop::RegisterLibraryFunction;
    const auto add = [](u32 index, std::function<u32(FileStream&, const u32*, u8*)> function) {
        RegisterLibraryFunction("FsMFStrm", index, [function](const u32* a, u8* ram) {
            return a[0] < 8 ? function(g_streams[a[0]], a, ram) : 0xFFFFFFFFu;
        });
    };
    const auto read = [](FileStream& f, const u32* a, u8* ram) {
        const u32 to = a[1] & 0x1FFFFFu;
        return a[1] && a[2] <= 0x200000u - to ? StreamTake(f, ram + to, a[2]) : 0xFFFFFFFFu;
    };
    add(10, [](FileStream& f, const u32*, u8*) { return u32(f.size != 0); });       // attached
    add(12, [](FileStream&, const u32*, u8*) { return 0u; });                       // imported, not called
    add(14, [](FileStream& f, const u32*, u8*) { return StreamReady(f); });
    add(15, read);
    add(16, read);                                                                  // the same, waiting
    add(18, [](FileStream& f, const u32* a, u8*) { return StreamTake(f, nullptr, a[1]); });
    add(19, [](FileStream& f, const u32* a, u8*) { f.position = (a[1] + 0x7FF) & ~0x7FFu; return 1u; });
    add(20, [](FileStream& f, const u32* a, u8*) {
        f.loop_start = (a[1] + 0x7FF) & ~0x7FFu;
        f.loop_end = (a[2] + 0x7FF) & ~0x7FFu;
        f.loops = f.loop_end > f.loop_start ? s32(a[3]) : 0;
        return 1u;
    });
    add(21, [](FileStream&, const u32*, u8*) { return kStreamRing; });
    RegisterLibraryFunction("FsMFStrm", 22, [](const u32*, u8*) { return 0u; });    // wakes the reader
}

// fsmfstrm_CallRpc(procedure, wait, arguments...)
void FileStreamCall(lifted::Context& c) {
    const u32 procedure = u32(c.r[4]), handle = u32(c.r[6]), to = u32(c.r[7]), size = u32(c.r[8]);
    c.r[2] = 0;
    if (procedure != 0x100000 || handle >= 8) return;
    FileStream& f = g_streams[handle];
    const u32 skip = f.position % 2048, sectors = (skip + size + 2047) / 2048;
    std::vector<u8> bytes(std::size_t(sectors) * 2048);
    if (!ps2host::GuestDisc().Read(f.sector + f.position / 2048, sectors, bytes.data())) {
        std::fprintf(stderr, "[fsmfstrm] read failed: sector %u + %u\n", f.sector, f.position);
        c.r[2] = ~0ull;
        return;
    }
    ps2host::GuestMemory().WriteBytes(to & 0x1FFFFFFFu, bytes.data() + skip, size);
    f.position += size;
    g_ended.push_back(handle);
    if (g_end_thread) {
        const u64 ra = c.r[31];
        c.r[4] = g_end_thread; c.r[31] = 0x001A0708ull;
        lifted::Call(c, 0x0010D890u);                       // WakeupThread
        c.r[31] = ra;
    }
    c.r[2] = 0;
}

// _ItoE_RpcThread: the thread that serves the module's calls into the EE.
void FileStreamEndThread(lifted::Context& c) {
    c.r[31] = 0x0019EAF0ull;
    lifted::Call(c, 0x0010D850u);                          // GetThreadId
    g_end_thread = u32(c.r[2]);
    for (;;) {
        while (!g_ended.empty()) {
            c.r[4] = g_ended.front(); g_ended.pop_front();
            c.r[31] = 0x0019EAA0ull;
            lifted::Call(c, 0x0019ED70u);            // mstrm_EndReading
        }
        c.r[31] = 0x0019EB20ull;
        lifted::Call(c, 0x0010D880u);                // SleepThread
    }
}

// FSSD.IRX calls the EE back (fssd#5, its server 0x102A) to say which sound streams started
// or ended. The engine has no RPC from the IOP to the EE, so the calls wait here and the
// game's own thread for them (IopToEeRpcThread, 0x00148410) runs its dispatcher (0x001482E0).
// EXPERIMENTAL: the module gets its answer at once, always 0; it does not read it.
struct EeCall { u32 procedure = 0; u8 data[32] = {}; };
std::deque<EeCall> g_ee_calls;
u32 g_ee_call_sema = 0;
constexpr u32 kEeCallBuffer = 0x00783140u;               // the server's own receive buffer

void RegisterCallsToEe() {
    using ps2host::iop::RegisterLibraryFunction;
    // sceSifBindRpc(client, server, mode): the client's server field, not 0 once bound.
    RegisterLibraryFunction("sifcmd", 15, [](const u32* a, u8* ram) {
        const u32 bound = 1;
        std::memcpy(ram + (a[0] & 0x1FFFFCu) + 0x24, &bound, 4);
        return 0u;
    });
    // sceSifCallRpc(client, procedure, mode, data, 0x20, answer, 4, 0, 0)
    RegisterLibraryFunction("sifcmd", 16, [](const u32* a, u8* ram) {
        const u32 at = a[3] & 0x1FFFFFu;
        if (at > 0x200000u - 32) return 0xFFFFFFFFu;
        EeCall call;
        call.procedure = a[1];
        std::memcpy(call.data, ram + at, 32);
        std::memset(ram + at, 0, 4);
        g_ee_calls.push_back(call);
        if (g_ee_call_sema) ps2host::SignalSemaphore(g_ee_call_sema);
        return 0u;
    });
}

void CallsToEeThread(lifted::Context& c) {
    const u32 sema[6] = {0, 255, 0, 0, 0, 0};             // count, max, initial count, ...
    ps2host::GuestMemory().WriteBytes(kEeCallBuffer, reinterpret_cast<const u8*>(sema), sizeof sema);
    c.r[4] = kEeCallBuffer;
    c.r[31] = 0x00148428ull;
    lifted::Call(c, 0x0010D960u);                          // CreateSema
    g_ee_call_sema = u32(c.r[2]);
    for (;;) {
        while (!g_ee_calls.empty()) {
            const EeCall call = g_ee_calls.front(); g_ee_calls.pop_front();
            ps2host::GuestMemory().WriteBytes(kEeCallBuffer, call.data, 32);
            c.r[4] = u64(s64(s32(call.procedure))); c.r[5] = kEeCallBuffer; c.r[6] = 32;
            c.r[31] = 0x00148428ull;
            lifted::Call(c, 0x001482E0u);                  // IopToEeRpcDispatch
        }
        c.r[4] = g_ee_call_sema;
        c.r[31] = 0x00148428ull;
        lifted::Call(c, 0x0010D9A0u);                      // WaitSema
    }
}

// TEMPORARY STUB, SILENT: FSSD.IRX (RPC 0x101A), FromSoftware's sound driver. It takes the
// sound banks and plays nothing. The bank transfer (fssdsynthTransBankStatus, 0x00149A80)
// waits for two answers: 0x40000800 "ready for the next part" (not 0) and 0x40000900 the
// bytes taken, which must be the part's size (0x00784D88) rounded up to 64.
std::vector<u8> SilentSoundServer(u32 procedure, const std::vector<u8>&) {
    u32 result = 0;
    if (procedure == 0x40000800) result = 1;
    if (procedure == 0x40000900) result = (u32(ps2host::GuestMemory().Read(0x00784D88u, 4)) + 63) & ~63u;
    std::vector<u8> answer(16, 0);
    std::memcpy(answer.data(), &result, 4);
    return answer;
}
}  // namespace

void RegisterGameOverrides() {
    // VU1 programs that read no MAC/STATUS flags skip them: about a third less VU1 time,
    // the garden's pictures identical (PC, 2026-12-23). --vu-exact turns it off.
    ps2host::SetVuFastDefault(true);
    ps2host::Override(0x0010D498u, PerformanceCountersStart, "scePcStart: no performance counters on the host");
    ps2host::Override(0x0011C280u, CdStream, "sceCdStream: the engine has no CDVDSTM.IRX");
    ps2host::Override(0x00119900u, PadCommandDone, "scePadSetMainMode: answer offset differs");
    ps2host::Override(0x00119A78u, PadCommandDone, "scePadSetActAlign: answer offset differs");
    ps2host::RegisterRpcServer(0x00004010u, FileStreamServer);
    // KUON_IOP_MODULES: 2 (default) runs the sound driver, 0 answers it silently, 1 runs every module.
    const char* modules = std::getenv("KUON_IOP_MODULES");
    const char mode = modules && *modules ? modules[0] : '2';
    if (mode == '0') ps2host::RegisterRpcServer(0x0000101Au, SilentSoundServer);
    ps2host::Override(0x0019E690u, FileStreamCall, "fsmfstrm_CallRpc: FSMFSTRM on the host");
    ps2host::Override(0x0019EAD0u, FileStreamEndThread, "_ItoE_RpcThread: FSMFSTRM on the host");

    // TEMPORARY, INTERPRETED: the SDK's sound driver (RPC 0x80000701) runs from the disc in
    // the engine's IOP interpreter. The opening movie waits on its audio buffer's position.
    ps2host::iop::RunModule("SDRDRV.IRX");
    ps2host::iop::EnableSound();

    if (mode == '2') {
        // TEMPORARY, INTERPRETED: the sound driver, its synthesizer and the SDK's MIDI modules alone, which import
        // nothing the engine lacks, and the sound streams (FSSDIVAG) over the host's FSMFSTRM.
        RegisterStreamLibrary();
        RegisterCallsToEe();
        ps2host::Override(0x00148410u, CallsToEeThread, "IopToEeRpcThread: FSSD's calls from the host");
        for (const char* module : {"MODMIDI.IRX", "MODHSYN.IRX", "MODSEIN.IRX", "FSSD.IRX", "FSSDSYTH.IRX", "FSSDIVAG.IRX"})
            ps2host::iop::RunModule(module);
        ps2host::iop::EnableSound();
        return;
    }
    // Mode 1 stops: FSMFSTRM calls sceSifBindRpc on the IOP, which the engine lacks.
    if (mode != '1') return;
    // TEMPORARY, INTERPRETED: FromSoftware's sound and streaming modules and the
    // SDK's MIDI ones run from the disc in the engine's IOP (R3000) interpreter.
    for (const char* module : {"MODMIDI.IRX", "MODHSYN.IRX", "MODSEIN.IRX", "FSSD.IRX", "FSSDSYTH.IRX",
                               "FSMFSTRM.IRX", "FSSDIVAG.IRX"})
        ps2host::iop::RunModule(module);
    ps2host::iop::EnableSound();
}
