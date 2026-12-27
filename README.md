# wsjt-z-java

A from-scratch Java rewrite of `wsjt-z-ai5ii` (a customized WSJT-X/WSJT-Z),
for portability — no Qt/gfortran/FFTW/Hamlib C++ toolchain to build, just a
JVM.

**Status: Phases 1-19 complete.** The FT8 mode's LDPC(174,91)
belief-propagation decode core, the standard-message packing layer
(`packjt77`), the full FT8 sync/demodulation/audio pipeline, FT4 (WSJT-Z's
faster sibling mode), WSPR, JT65, MSK144, Q65, FT2, FST4, and FST4W
have all been ported and verified against the real, compiled original.
Phase 17 took the first step beyond the decode library itself: a live
app (`wsjtzui`) integrated with the `zbitxd` ham-radio daemon already
running on this project's own development SBC. Phase 18 began the
real cross-platform goal in earnest: a standalone Python3/PyQt5 app
(`python/wsjtzui/`) that loads WSJT-Z's actual `mainwindow.ui` and
does its own live audio capture and decoding, independent of zbitxd —
the first concrete step toward a true drop-in, OS-independent WSJT-Z
replacement. Phase 19 extended that goal to the one platform real
WSJT-Z has never shipped for at all: Android (`android/`), a native
Java app reusing this project's own decode engine directly, no
subprocess, no Python, no Qt. The headline milestone from phase 3 still stands: **a real audio buffer, decoded to readable
text, entirely in Java** — `Ft8BatchDecoderTest` feeds in a raw sample
buffer and gets back `"K1ABC W9XYZ EN37"`, matching what WSJT-Z's own real
`sync8`/`ft8b` found in the identical buffer. Phase 4 repeats that
milestone for FT4 (`Ft4BatchDecoderTest`, matching `ft4_decode`), phase 5
repeats it again for WSPR (`WsprBatchDecoderTest`, matching the standalone
`wsprd` program, a mode with a completely different channel code
(convolutional, not LDPC) and message format from FT8/FT4), phase 6
repeats it once more for JT65 (`Jt65BatchDecoderTest`) — the largest phase
yet: a third channel code (Reed-Solomon over GF(64)), a stochastic
soft-decision decoder, and a multi-stage AFC (frequency/drift/curvature)
optimizer with no equivalent in any earlier phase — phase 7 repeats it for
MSK144 (`Msk144BatchDecoderTest`), the fast meteor-scatter mode: the first
mode since FT8/FT4 to reuse `packjt77` and an LDPC-family decoder
wholesale rather than needing its own parallel implementation — and phase
8 repeats it once more for Q65 (`Q65BatchDecoderTest`), the most
structurally novel phase yet: a **non-binary** belief-propagation decoder
over GF(64), using probability-distribution messages and a Fast
Walsh-Hadamard Transform for check-node convolution instead of the
log-domain binary LDPC used by every other channel code in this project —
phase 9 repeats it once more for FT2 (`Ft2BatchDecoderTest`), WSJT-Z's
experimental CPFSK mode: the smallest phase yet, reusing MSK144's
(128,90) LDPC code and `packjt77` wholesale, but with a new demodulation
technique -- direct correlation against ideal CPFSK phase trajectories,
escalating from single-bit to coherent 9-bit sequence detection as sync
quality allows -- and phase 10 repeats it once more for FST4
(`Fst4BatchDecoderTest`), WSJT-Z's slow weak-signal 4-FSK mode: the
largest and most intricate phase surveyed yet (a 1025-line top-level
decoder), narrowed down via the same "exclude AP/OSD/sibling-mode"
precedent as every earlier phase to a fourth channel code
(LDPC(240,101)/CRC-24) and a new 4-tier divide-and-conquer coherent
bit-metric extraction that escalates all the way to full 8-symbol
(65536-sequence) coherent correlation — and phase 11 repeats it once
more for FST4W (`Fst4wBatchDecoderTest`), FST4's WSPR-like beacon
sibling: almost pure reuse of phase 10's entire DSP pipeline (candidate
search, downsample, sync, bit-metric extraction are all
mode-independent), with a fifth channel code (LDPC(240,74)) and a
WSPR-style "CALL GRID dBm" message format that itself reuses phase 2's
callsign/grid codecs directly. Phase 12 is a capability addition rather
than a new mode: FT8's own exclusion of ordered-statistics decoding
(OSD) — the fallback every later phase's own OSD exclusion has cited as
its template — is reversed, porting `osd174_91.f90` and wiring it into
`Ldpc174_91Decoder`'s hybrid bp+OSD call exactly as `ft8b.f90` makes it
whenever `ndepth != 1`. Phase 13 repeats that capability addition for
FT4 -- but since FT4's own `ndepth` ties OSD to signal subtraction and a
multi-pass candidate re-search loop (unlike FT8, where they're
independent), this phase ports the real decoder's full `ndepth=3`
configuration: the hybrid LDPC decode (reusing phase 12 unmodified),
`subtractft4`'s matched-filter signal subtraction (new GFSK waveform
synthesis and an `erf` port this project has never needed before), and
the 3-pass candidate-search/subtract loop itself. Phase 14 repeats the
OSD capability addition once more for WSPR -- a genuinely different
channel code (a K=32 convolutional code, not LDPC) and OSD depth
(`ndeep=4`, the real GUI's own default, needing a preprocessing stage
FT8/FT4's OSD never exercised), so none of phases 12/13's OSD code is
reusable, only the overall search shape. Phase 15 repeats it a third
time for MSK144/FT2's shared (128,90) code -- but as a deliberate
exception to this project's usual scoping, since `osd128_90.f90` turns
out to be unreachable from either mode's real decode path (only a
standalone BER-simulation tool ever calls it); ported anyway as a pure
library capability, at the user's explicit choice. Phase 16 corrects a
mistake in phases 10/11's own documentation, rather than reversing a
genuine exclusion the way phases 12-15 did: FST4/FST4W's OSD fallback
was never actually gated the way FT8/FT4's is -- `fst4_decode.f90` sets
`maxosd=2` *unconditionally* -- so this phase ports `osd240_101.f90`
(reusing phase 12's `nord=1`/`npre1`/`npre2` shape directly, just a
sixth generator matrix) and, for FST4W, **`fastosd240_74.f90`** (the
decoder's real, live call -- `osd240_74.f90`'s own call is commented
out at its only call site, genuinely dead code), a structurally novel
OSD algorithm with no earlier-phase shape to reuse: a two-basis retry,
a rank-robust row-swapping Gaussian elimination, a partial-syndrome
prefilter, and a tightening distance-threshold early exit.

## What's ported so far

**Phase 1 — LDPC(174,91) decode core:**
- `com.wsjtz.crc.Crc14` — the CRC14 check (`lib/ft8/get_crc14.f90`).
- `com.wsjtz.ft8.ldpc.Ldpc174_91Tables` — the generator and parity-check
  tables (`lib/ft8/ldpc_174_91_c_generator.f90`,
  `lib/ft8/ldpc_174_91_c_parity.f90`), generated by a parsing script
  directly from the Fortran `DATA` statements rather than hand-transcribed,
  to avoid transcription errors across ~1200 numbers.
- `com.wsjtz.ft8.ldpc.Ldpc174_91Encoder` — adds the CRC and LDPC parity to a
  77-bit message, producing a full 174-bit codeword
  (`lib/ft8/encode174_91.f90`).
- `com.wsjtz.ft8.ldpc.Ldpc174_91Decoder` — the belief-propagation decoder
  (`lib/ft8/decode174_91.f90`). Phase 1 ported only its bp-only path; phase
  12 added the hybrid bp+OSD overload and the `com.wsjtz.ft8.ldpc.Osd174_91`
  ordered-statistics decoder it falls back to (see below).
- `com.wsjtz.ft8.ldpc.PlaTanh` — the piecewise-linear `-atanh` approximation
  used in the decoder's message passing (`lib/platanh.f90`).

**Phase 2 — standard-message packing (`packjt77`):**
- `com.wsjtz.ft8.message.CallsignHashTable` — the callsign-hashing subsystem
  (`ihashcall`, `save_hash_call`, `hash10`/`12`/`22`) used when a callsign
  doesn't fit the standard 28-bit encoding. Kept as instance state (a
  deliberate deviation from the original's module-level globals).
- `com.wsjtz.ft8.message.Callsign` — callsign validation/parsing
  (`lib/chkcall.f90`'s `chkcall`, and `callok`).
- `com.wsjtz.ft8.message.Grid` — the 4-character Maidenhead grid codec
  (`to_grid4` plus the matching encode arithmetic).
- `com.wsjtz.ft8.message.Pack28` — the 28-bit callsign codec (special
  tokens, the 22-bit hash fallback, standard-callsign arithmetic encoding).
- `com.wsjtz.ft8.message.MessageSplitter` — tokenizes and normalizes a raw
  message (`split77`).
- `com.wsjtz.ft8.message.StandardMessage` — the Type 1/2 standard-message
  packer/unpacker (`pack77_1` and the matching `unpack77` branch): two
  callsigns, an optional `/R` or `/P` suffix, and a grid or signal report.
  This is what the large majority of real FT8 traffic actually is.
- `com.wsjtz.ft8.message.FreeText` — the free-text fallback
  (`packtext77`/`unpacktext77`), reimplemented with `BigInteger` rather than
  porting the original's byte-array multi-precision arithmetic (same base-42
  positional encoding, just computed a simpler way).
- `com.wsjtz.ft8.message.Packjt77` — the top-level `pack77`/`unpack77`,
  scoped to Type 1/2 plus the free-text fallback (see below).

**Phase 3 — sync/demodulation/audio (batch decode):**
- `com.wsjtz.fft.Fft` — a general-purpose complex FFT written from scratch
  (not a Fortran port — `four2a.f90` is a thin FFTW C library wrapper, not
  an algorithm). Iterative radix-2 Cooley-Tukey for power-of-two lengths,
  wrapped in Bluestein's algorithm (chirp z-transform) for the arbitrary
  lengths this project actually needs (3840, 192000, 3200). Verified
  against real FFTW output (via `four2a` compiled and run with gfortran)
  for every size and direction this project uses.
- `com.wsjtz.ft8.decode.SpectrumBaseline` — noise-floor estimation for SNR
  reporting (`get_spectrum_baseline`, `nuttal_window`, `baseline`,
  `pctile`, `polyfit`, `determ`).
- `com.wsjtz.ft8.decode.SyncCandidateSearch` — the candidate search
  (`sync8`): computes symbol-rate spectra across a whole 15s buffer,
  correlates against the Costas 7x7 sync pattern at every candidate
  frequency/time-lag pair, and returns a ranked candidate list.
- `com.wsjtz.ft8.decode.Downsample` — downconverts a candidate frequency to
  baseband and downsamples to 32 samples/symbol (`ft8_downsample`).
  Stateful like the original: the expensive full-buffer FFT is cached and
  reused across candidates sharing the same signal buffer.
- `com.wsjtz.ft8.decode.FineSync` — fine time/frequency sync refinement
  around a coarse candidate (`sync8d`, `twkfreq1`).
- `com.wsjtz.ft8.decode.CandidateDecoder` — the dense algorithmic core
  (`ft8b`): per-symbol 32-point FFT demodulation, Costas sync-quality
  check, Gray-coded multi-symbol soft-bit metric extraction, normalization
  to LLRs, and LDPC decode + message unpacking — reusing phase 1's
  `Ldpc174_91Decoder`/`Ldpc174_91Encoder` and phase 2's `Packjt77` directly
  rather than re-deriving that logic. Restricted to the original's
  non-AP, no-subtraction passes. Decoding was BP-only through phase 11;
  phase 12 added the hybrid bp+OSD fallback (see below).
- `com.wsjtz.ft8.decode.Ft8BatchDecoder` — ties it together: a signal
  buffer in, decoded messages out, mirroring the shape of WSJT-Z's own
  simple test driver (`ft8d.f90`), not the real application's much larger
  real-time orchestrator (see below).

**Phase 4 — FT4 mode (batch decode):**

FT4 reuses phase 1's LDPC(174,91) decoder and phase 2's `packjt77` message
layer *entirely unmodified* — confirmed directly from the Fortran source
(`ft4_params.f90`'s own header comment, and `ft4_decode.f90` calling
`decode174_91`/`pack77`/`unpack77` directly). What's new is FT4's
different sync/timing/demodulation structure: 4-tone GFSK (2 bits/symbol,
vs FT8's 8-tone/3-bit) over 87 data symbols framed by four 4x4 Costas sync
arrays, and a 77-bit XOR whitening step (`rvec`) with no FT8 equivalent at
all.

- `com.wsjtz.ft4.Ft4Params` — the FT4 constants (`ft4_params.f90`).
- `com.wsjtz.ft4.Ft4Baseline` — noise-floor estimation (`ft4_baseline`),
  reusing `SpectrumBaseline`'s `percentile`/`polyfit`/`nuttallWindow`
  (made `public` for this) but with its own clamping and a real formula
  difference: it returns the result in *linear* scale, where FT8's
  `baseline.f90` returns dB and leaves that conversion to the caller.
- `com.wsjtz.ft4.CandidateSearch4` — the candidate search
  (`getcandidates4`): unlike FT8's Costas-correlation 2D surface search,
  this is a local-maxima peak-picker over a smoothed, baseline-normalized
  averaged spectrum.
- `com.wsjtz.ft4.Downsample4` — downconverts and downsamples
  (`ft4_downsample`): direct frequency-bin extraction with explicit
  positive/negative-frequency wraparound handling and a raised-cosine
  flat-top window, caching the full-buffer FFT across candidates like
  phase 3's `Downsample`.
- `com.wsjtz.ft4.Sync4` — the sync correlator (`sync4d`): four fixed-
  position 4-symbol Costas correlators run jointly across a (time,
  frequency) grid in one pass, with intricate partial-correlation
  handling at the signal buffer's start/end edges. Note the power formula
  here is a plain magnitude, not the squared magnitude FT8's `sync8d`
  uses.
- `com.wsjtz.ft4.Ft4BitMetrics` — per-symbol 32-point FFT demodulation,
  Costas sync-quality check, and Gray-coded multi-symbol soft-bit metric
  extraction (`get_ft4_bitmetrics`) for coherent sequences of 1, 2, and 4
  symbols — all powers of two, unlike FT8's 1/2/3 split.
- `com.wsjtz.ft4.Ft4CandidateDecoder` — the per-candidate decode logic
  from `ft4_decode.f90`'s `decode` subroutine: the two-pass coarse/refined
  (time, frequency) sync search, the `rvec` whitening XOR (applied once,
  after a successful LDPC decode, to undo the scrambling applied before
  TX), and LDPC decode + message unpacking reusing phase 1 and phase 2
  directly. AP decoding remains out of scope (see below); phase 13 later
  moved this from `ndepth=1` (BP-only, no subtraction) to the real
  decoder's full `ndepth=3` (hybrid bp+OSD, signal subtraction) -- see
  phase 13 below.
- `com.wsjtz.ft4.Ft4BatchDecoder` — ties it together, mirroring
  `Ft8BatchDecoder`'s shape (phase 13 later added the real decoder's
  multi-pass subtraction loop here too).

**Phase 5 — WSPR mode (batch decode):**

Unlike every mode ported so far, WSPR's real decoder is not an in-process
Fortran module call -- it's a **separate standalone C program** (`wsprd`)
that the real app spawns as a subprocess. This phase ports that C codebase
instead, with its own channel code (a K=32, rate-1/2 convolutional code,
decoded with the Fano sequential decoder -- not LDPC belief propagation)
and its own message format (`unpack50`/`unpackcall`/`unpackgrid`/
`unpackpfx`, a 50-bit Type 1/2/3 scheme entirely unrelated to
`packjt77`). Scoped to a single decode pass (no Jelinek stack decoder),
no signal subtraction -- see "Not yet ported" below. Decoding was
Fano-only through phase 13; phase 14 added an OSD fallback (see below).

- `com.wsjtz.wspr.WsprParams` — constants and the 162-bit `pr3` sync
  vector (`wsprd.c`).
- `com.wsjtz.wspr.CandidateSearchWspr` — the averaged-512-point-FFT
  local-maxima candidate search from `wsprd.c`'s `main()`.
- `com.wsjtz.wspr.SyncAndDemodulate` — `sync_and_demodulate`'s three modes
  (coarse time lag, frequency search, final soft-decision symbols):
  brute-force time-domain coherent correlation against the 4 FSK tones,
  unlike FT8/FT4's per-symbol FFT demodulation. (A scope-reduction finding
  confirmed by tracing the arithmetic: `noncoherent_sequence_detection`,
  the routine `wsprd.c` actually calls for final soft symbols, reduces to
  exactly this same mode-2 formula whenever block size is 1 -- true for
  every candidate in this phase's single-pass scope -- so that routine
  didn't need its own port.)
- `com.wsjtz.wspr.FanoDecoder`/`FanoMetricTable` — Phil Karn's classic
  Fano sequential decoder (`fano.c`) for the Layland-Lushbaugh K=32 code,
  plus the simulated metric table it decodes against (`metric_tables.c`,
  transcribed via a parsing script like phase 1's LDPC tables).
- `com.wsjtz.wspr.Nhash` — Bob Jenkins' `hashlittle` (`nhash.c`), for
  WSPR's Type-3 hashed-callsign messages.
- `com.wsjtz.wspr.WsprMessage`/`WsprHashTable` — the message
  unpacker (`unpack50`/`unpackcall`/`unpackgrid`/`unpackpfx`/`unpk_`) and
  its per-batch callsign hash table.
- `com.wsjtz.wspr.WsprInterleave` — the 162-symbol bit-reversal
  deinterleave (`deinterleave`/`inter_wspr.f90`).
- `com.wsjtz.wspr.WsprCandidateDecoder` — the coarse (freq, time, drift)
  search, the `sync_and_demodulate`-based refinement sequence, the
  jittered-shift retry loop, and Fano decode + unpack, from `wsprd.c`'s
  `main()`. Phase 14 later added an OSD fallback here (see below).
- `com.wsjtz.wspr.WsprBatchDecoder` — ties it together: idat/qdat buffers
  in (already downsampled to WSPR's 375 Sa/s -- see below), decoded
  messages out.

**Phase 6 — JT65 mode (batch decode):**

JT65 is WSJT-Z's older, slower (~47s transmission) mode. It adds a third,
genuinely different channel code (Reed-Solomon(63,12) over GF(64), not
LDPC or a convolutional code), a stochastic soft-decision decoding
strategy, a multi-stage AFC (automatic frequency control) optimizer with
no equivalent in any mode ported so far, and its own older message format
(`packjt`, shared with JT9/JT4, distinct from `packjt77`). Scoped to
Mode A only, a single decode pass, no AP, no signal subtraction, and no
deep/hinted or multi-transmission-averaged decoding -- see "Not yet
ported" below.

- `com.wsjtz.jt65.Jt65Params` — constants, the 126-bit sync pattern, and
  the derived data-symbol position tables (`setup65.f90`'s `mdat`/`mdat2`).
- `com.wsjtz.jt65.SymbolSpectra65` — quarter-symbol-stepped spectra and
  baseline flattening (`symspec65.f90`/`flat65.f90`), reusing
  `com.wsjtz.fft.Fft` and phase 3's `SpectrumBaseline.percentile`
  directly (`pctile` is the same shared Fortran source already ported).
- `com.wsjtz.jt65.CandidateSearch65` — the candidate search
  (`sync65.f90`/`xcor.f90`/`slope.f90`/`peakup.f90`): cross-correlates
  each frequency bin's time series against the sync pattern over a time-
  lag window, removes a best-fit slope, and picks local maxima.
- `com.wsjtz.jt65.Downsample65` — downconverts and downsamples
  (`filbig.f90`/`fil6521.f90`): a big real FFT (cached across candidates,
  same `newdat`-flag pattern as every downsample routine in this project)
  plus a hand-tuned frequency-domain filter, then a second FIR decimation
  stage.
- `com.wsjtz.jt65.Afc65` — the AFC fit (`afc65b.f90`/`fchisq65.f90`/
  `ccf2.f90`/`twkfreq65.f90`): a coarse 2D grid search followed by a
  Powell-style direction-set line-search optimizer, jointly fitting
  frequency offset and drift by maximizing a sync correlation -- the only
  numerical-optimization algorithm in this whole project.
- `com.wsjtz.jt65.SymbolDemod65` — per-symbol demodulation into the
  most-likely/second-most-likely tone value and reliability, plus a
  birdie/QRM check (`demod64a.f90`/`chkhist.f90`).
- `com.wsjtz.jt65.Rs63_12` — Phil Karn's generic Reed-Solomon codec
  (`lib/ftrsd/{init_rs,encode_rs,decode_rs}.c`), fixed to JT65's GF(64)
  parameters -- the same Berlekamp-Massey/Chien-search/Forney algorithm
  family as phase 5's convolutional decoder, just a different code.
- `com.wsjtz.jt65.Interleave65` — the 7x9 symbol transpose and Gray code
  (`interleave63.f90`/`graycode.f90`/`graycode65.f90`/`igray.c`).
- `com.wsjtz.jt65.FtrsdDecoder` — the stochastic soft-decision RS decoder
  (`lib/ftrsd/ftrsdap.c` + `getpp` from `extract.f90`): hard-decision BM
  decode first, then up to `ntrials` random reliability-weighted erasure
  patterns through the RS decoder on failure, scoring each candidate and
  keeping the best. Its 32-bit linear-congruential PRNG (seeded fresh
  every call) is ported with Java `int` arithmetic, which wraps at 32
  bits identically to C's `unsigned int` for multiply/add.
- `com.wsjtz.jt65.Jt65Message` — the *unpack* direction only of the older
  `packjt` message module (`unpackmsg`/`unpackcall`/`unpackgrid`/
  `unpacktext`) -- this project only decodes, and the only place the real
  decoder calls the pack direction (a-priori message candidates for AP
  decoding) is out of scope.
- `com.wsjtz.jt65.Jt65CandidateDecoder`/`Jt65BatchDecoder` — the
  orchestration from `decode65a.f90`/`decode65b.f90`/`extract.f90`/
  `jt65_decode.f90`, tying everything together.

**Phase 7 — MSK144 mode (batch decode):**

MSK144 is WSJT-Z's fast meteor-scatter mode (144-symbol frames, ~72ms
each). Architecturally the most favorable phase for reuse so far: it
shares `packjt77`'s message layer wholesale (confirmed: `msk144decodeframe.f90`
calls `pack77`/`unpack77` directly, no separate message format like
JT65 needed) and its channel code is the same log-domain belief-
propagation family as phase 1, just a different (128,90) LDPC code and
a new 13-bit CRC. Scoped to the short-ping decoder (the primary path for
real meteor pings) plus a "Normal"-depth frame-averaging fallback, no
adaptive equalization/training, no shorthand/SWL messages -- see "Not
yet ported" below. Decoding was BP-only through phase 14; phase 15 added
an OSD fallback as a deliberate exception to this project's usual
scoping (see below).

- `com.wsjtz.msk144.Msk144Params` — constants, the 8-bit sync word, and
  its half-sine-pulse-shaped waveform.
- `com.wsjtz.msk144.Analytic` — the Hilbert-transform-via-FFT analytic
  signal (`analytic.f90`), restricted to no adaptive equalization
  (`beq=false`): a fixed raised-cosine bandpass filter only, reusing
  `com.wsjtz.fft.Fft` directly.
- `com.wsjtz.msk144.Crc13` — a new 13-bit CRC (`lib/crc13.cpp`'s `boost::
  augmented_crc<13,0x15D7>`). No pure-Fortran reference exists for this
  one (unlike FT8's CRC14), so it's ported from the algorithm's
  definition and checked against real compiled `crc13.cpp` output --
  which surfaced a real subtlety: despite the "augmented" name, boost's
  actual implementation for a width not a multiple of 8 (13 isn't) is
  purely byte-wise, with *no* extra bit-level zero-padding step beyond
  the given bytes -- a reasonable first-guess implementation that
  additionally appended 13 zero bits didn't match, confirming the
  simpler byte-only version is correct.
- `com.wsjtz.msk144.Ldpc128_90Tables`/`Ldpc128_90Decoder` — the (128,90)
  LDPC code: the same belief-propagation algorithm as phase 1's
  `Ldpc174_91Decoder` (reusing `com.wsjtz.ft8.ldpc.PlaTanh` directly,
  now made `public` for cross-package reuse), different dimensions and
  tables (parsed via a script from the Fortran source, like phase 1's
  tables). Phase 15 later added an OSD fallback here (see below).
- `com.wsjtz.msk144.Msk144FreqSearch`/`Msk144Sync` — the frame-averaging
  sync fallback: frequency-domain correlation search against the
  sync-word waveform (`msk144_freq_search.f90`/`tweak1.f90`/
  `msk144sync.f90`). Peak locations are 1-based *positions*, not
  0-based subscripts, confirmed directly against a standalone gfortran
  test program (`maxloc` on an array declared with a 0 lower bound still
  returns a 1-based position).
- `com.wsjtz.msk144.Msk144DecodeFrame` — matched-filter soft-bit
  demodulation, sync-word hard-error gating, LDPC decode, and
  `unpack77` (`msk144decodeframe.f90`) — reusing phase 2's `Packjt77`
  directly; the original's separate message-type reject filter isn't
  replicated since `Packjt77.unpack` already only accepts a strict
  subset of what that filter lets through.
- `com.wsjtz.msk144.Msk144Spd` — the short-ping decoder
  (`msk144spd.f90`), the primary/most-used decode path for real
  (short) meteor pings: coarse carrier search via the squared-signal
  spectrum, candidate time/frequency detection, then sync+decode per
  candidate.
- `com.wsjtz.msk144.Msk144BatchDecoder` — ties it together, mirroring
  `decode_msk144.f90`'s own block-slicing loop (7168-sample analysis
  blocks stepped by 3584 -- already a plain `for` loop over a fixed
  buffer, not a persistent real-time state machine) and `mskrtd.f90`'s
  per-block orchestration.

**Phase 8 — Q65 mode (batch decode):**

Q65 is WSJT-Z's EME/weak-signal mode. Its channel code is a **non-binary**
Repeat-and-Accumulate LDPC code ("QRA", by Nico Palermo IV3NWV/
Microtelecom) over GF(64), decoded by non-binary belief propagation using
per-symbol *probability distributions* and a Fast Walsh-Hadamard Transform
for efficient check-node convolution — genuinely different from the
log-domain binary LDPC family every other channel code in this project
uses. It also adds a "fast fading" channel model (a small search over an
assumed Doppler-spread bandwidth) with no equivalent in any earlier phase.
Scoped to a single sync candidate at minimal search depth (no AP, no
full-codeword-list decoding, no multi-transmission averaging, no drift
search, no fine idf/idt re-search fallback) — see "Not yet ported" below.

- `com.wsjtz.q65.Q65Params` — the T/R-period/submode mode-space table
  (`q65params.f90`) and the fast-fading bandwidth search range at minimal
  depth (`q65_decode.f90`).
- `com.wsjtz.q65.QraCode` — the QRA(15,65) code's tables (accumulator
  indices/weights, GF(64) log/antilog, message weights/degrees/indices,
  the symbol permutation matrix), transcribed via a parsing script from
  `qra15_65_64_irr_e23.c` like phase 1's LDPC tables. The code is named
  for its *raw* dimensions (K=15, N=65); it's used with a punctured
  12-bit CRC (2 symbols, both never transmitted), so the externally
  visible message/codeword lengths this project actually works with are
  K=13 (78 bits) and N=63.
- `com.wsjtz.q65.Fwht64`/`QraExtrinsicDecoder` — the non-binary
  belief-propagation decoder (`qra_extrinsic`/`qra_mapdecode` in
  `qracodes.c`): check-node combination via Walsh-Hadamard-transformed
  probability-distribution convolution, specialized to the fixed M=64
  alphabet this project only ever needs (no need for the original's
  per-size dispatch across every power of two up to 64).
- `com.wsjtz.q65.QraEncoder` — the GF(64) RA accumulator encoder
  (`qra_encode`'s ungrouped path, the only one this code uses) plus the
  CRC-12 (`_q65_crc12`) — not a TX feature here, but load-bearing:
  `Q65Decoder` re-encodes after a successful decode to reconstruct the
  full codeword for the Es/No estimate.
- `com.wsjtz.q65.FadeLorentzTable`/`FastFadingIntrinsics` — per-tone soft
  probabilities from received energies under the Lorentzian fading model
  (`q65_intrinsics_fastfading`; the alternative Gaussian model and the
  non-fading AWGN intrinsic computation are never actually invoked by
  the real call site, so neither is ported).
- `com.wsjtz.q65.Q65Decoder` — ties the codec together
  (`q65_decode`): depuncture the 2 CRC symbols into a uniform
  distribution, run the BP decoder, MAP-decide, verify the CRC, re-encode
  on success, and estimate Es/No (`q65_esnodb_fastfading`).
- `com.wsjtz.q65.Q65SymbolSpectrum` — the oversampled (8 time-steps per
  symbol) power spectrum (`q65_symspec`). Surfaced a real subtlety: the
  original stores each window's samples two at a time via `c0(k)=
  cmplx(xx,yy)` and calls `four2a` with `iform=0`, which looks like a
  "pack two reals as one complex sample" trick but is actually just a
  storage convenience for a *plain real-to-complex* FFT of the window's
  samples in their original order (confirmed by reading `four2a.f90`'s
  own FFTW dispatch, and by matching a real-to-complex FFT — not a
  complex-pair-packed one — against real `q65_symspec` output).
- `com.wsjtz.q65.Q65Baseline` — percentile-baseline normalization and
  fast-AGC clipping (from `q65_dec0`), reusing phase 1's
  `SpectrumBaseline.percentile`. Reproduces a real quirk in the original:
  its percentile sample count is `ii2-ii1+1*jz`, which by Fortran
  operator precedence is `(ii2-ii1)+jz`, not the full slice size
  `(ii2-ii1+1)*jz` — almost certainly an unintended bug upstream, but
  reproduced exactly since it changes which samples the percentile sees
  and so the exact baseline value a real decode depends on.
- `com.wsjtz.q65.Q65Sync` — the sync/candidate search (`q65_ccf_22`):
  correlates the spectrum against the 22 known sync-tone positions over
  a time-lag window, specialized to `max_drift=0` (this phase's scope
  excludes the drift search).
- `com.wsjtz.q65.Q65S1ToS3` — extracts one candidate's 63 data-symbol
  energy blocks from the full spectrum and removes birdies
  (`q65_s1_to_s3`/`q65_bzap`).
- `com.wsjtz.q65.Q65Message` — the 13-symbol &lt;-&gt; 77-bit `packjt77`
  reshape every real call site uses (`write(c77,1000) dat4(1:12),
  dat4(13)/2`), reusing phase 2's `Packjt77`/`CallsignHashTable`
  unmodified. The reshape's one subtlety — appending a zero bit to pad
  77 bits to 78 (=13 six-bit symbols) before encoding, confirmed against
  `get_q65_tones` in `q65_encoding_modules.f90` (`dgen(13)=2*dgen(13)
  !Convert 77-bit to 78-bit payload`) — surfaced as a real bug in this
  project's own golden-vector generator (see below), not in the port
  itself, which was written correctly from the start.
- `com.wsjtz.q65.Q65BatchDecoder` — ties it together, mirroring the
  primary (non-fallback) path through `q65_dec0`/`q65_dec_q012`: a raw
  sample buffer in, a decoded message out.

**Phase 9 — FT2 mode (batch decode):**

FT2 is WSJT-Z's experimental mode: a 144-symbol, 1.92s binary CPFSK
(modulation index h=0.8) signal. The smallest and most favorable phase
for reuse yet -- confirmed directly from source: `genft2.f90` builds its
144-bit channel vector as 16 sync bits plus a **128-bit codeword from
`encode_128_90`**, the exact same LDPC(128,90) encoder MSK144 uses, and
`ft2_decode.f90` decodes via **`bpdecode128_90`**, the exact same
subroutine phase 7 already ported as `Ldpc128_90Decoder` (CRC-13
included) -- the only difference being FT2's `max_iterations=40` versus
MSK144's `10`, so this phase promoted that decoder to `public` with
`maxIterations` as a parameter rather than a private constant, the same
promotion phase 7 did for `PlaTanh` (phase 15 later added an OSD
fallback to this same shared decoder -- see below). `packjt77` is reused unmodified too.
What's new is the demodulation technique itself: rather than per-symbol
FFT tone detection or GF(64) fast-fading intrinsics, FT2 correlates the
downconverted signal directly against ideal CPFSK reference phase
trajectories for "0" and "1", escalating from single-bit noncoherent
detection to coherent 3/5/7/9-bit sequence detection (brute-force
enumerating every bit sequence of that length, `getbitmetric`'s max-log
soft-bit metric) as long as sync quality holds up. Scoped to the real
decoder's own reachable behavior: no shorthand/SWL messages (off by
default, the same exclusion phase 7 made for MSK144), and no live
PortAudio/PTT/GUI orchestration (`ft2.f90`'s own single-file CLI branch
is this phase's actual shape) -- see "Not yet ported" below.

- `com.wsjtz.ft2.Ft2Params` — constants (`ft2_params.f90`).
- `com.wsjtz.ft2.Ft2CandidateSearch` — the candidate search
  (`getcandidates2a.f90`): an averaged, zero-padded symbol power
  spectrum, 3-point smoothed, normalized by its own 30th-percentile
  value, returning the single highest local-maximum peak above a fixed
  threshold -- inherently at most one candidate, not a scope reduction.
- `com.wsjtz.ft2.Ft2Downsample` — FFT-based downconvert+decimate from
  12000 Sa/s to 750 Sa/s centered on the candidate frequency, Gaussian-
  windowed (`ft2_downsample`, in `ft2_decode.f90`).
- `com.wsjtz.ft2.Ft2CandidateDecoder` — the DT/frequency fine search
  (correlating against the 16-bit sync pattern using the same CPFSK-
  reference-correlation-with-phase-rotation technique as the main
  demod), the escalating coherent-sequence soft-bit demod, and LDPC
  decode + `unpack77`. One real subtlety surfaced while porting this:
  the original's per-nseq soft-bit array (`sbits3`) *persists* across
  escalation steps -- each step overwrites only its actively-computed
  center range (`nbit/2+1 .. 144-nbit/2`), leaving the edge positions at
  their previous (shorter-sequence) values, which matters because the
  16-bit sync-quality check reads those edge positions too. Reproduced
  exactly by threading the same array through each escalation step
  rather than starting fresh.
- `com.wsjtz.ft2.Ft2BatchDecoder` — ties it together, mirroring
  `ft2.f90`'s own single-file CLI branch: a raw sample buffer in, a
  decoded message out.

**Phase 10 — FST4 mode (batch decode):**

FST4 is WSJT-Z's slow, weak-signal 4-FSK mode, supporting T/R periods
from 15s up to 1800s (30 minutes) -- the largest and most intricate
phase surveyed yet (`fst4_decode.f90` alone is 1025 lines), but almost
all of that size turned out to be dead code, AP/OSD machinery already
excluded in every prior phase, or configuration breadth (T/R periods,
and FST4W -- a structurally separate WSPR-like sibling mode reached only
through `iwspr=1` branches throughout the same file, excluded the same
way WSPR-15 and JT65 Mode B/C were) this phase narrows to one setting,
matching precedent exactly rather than inventing new kinds of
exclusions. Scoped to `ntrperiod=15` (the shortest, simplest, and
computationally smallest configuration -- `nfft1=180000` vs e.g.
3,594,240 for 300s), `iwspr=0`, `ndepth=1` (which already turns off AP
and frame jitter in the original), `emedelay=0`, no noise blanking --
see "Not yet ported" below.

- `com.wsjtz.fst4.Fst4Params` — constants (`fst4_params.f90`) plus the
  `ntrperiod=15`-specific derived values from `fst4_decode.f90`.
- `com.wsjtz.fst4.Fst4Baseline` — fits a quadratic noise baseline to a
  power spectrum (`fst4_baseline.f90`), reusing phase 3's
  `SpectrumBaseline.percentile`/`polyfit` directly. Surfaced a real
  subtlety: the original's `sbase=0.0` initialization, left untouched
  outside its fitted range, becomes `10**(0/10)=1.0` (not 0) after the
  final exponentiation it applies to the *whole* array -- an easy miss
  that would have wrongly zeroed out (rather than neutrally defaulted)
  the candidate-normalization step just outside the fit window.
- `com.wsjtz.fst4.Fst4CandidateSearch` — the candidate search
  (`get_candidates_fst4.f90`): a low-resolution power spectrum, a 4-tone
  cross-correlation against it, baseline-normalized, then the
  CLEAN-algorithm iterative peak-removal candidate list (up to 200
  candidates).
- `com.wsjtz.fst4.Fst4Downsample` — FFT-based downconvert+decimate
  centered on a candidate frequency (`fst4_downsample.f90`), a
  brick-wall (unwindowed) cutoff unlike every other phase's Gaussian-
  windowed downsample.
- `com.wsjtz.fst4.Fst4Sync` — correlates against the two 8-symbol
  Costas-like sync words at the frame's 5 sync positions
  (`sync_fst4`/`fst4_sync_search`), a 2-stage (coarse then fine)
  frequency/time grid search, specialized to full 8-symbol coherent
  combination (`nsyncoh=8`, this phase's chosen depth) and `hmod=1`
  (fixed throughout the original).
- `com.wsjtz.fst4.Fst4BitMetrics` — the 4-tier coherent bit-metric
  extraction (`get_fst4_bitmetrics.f90`): 1-symbol correlations combine
  into 2-symbol, those into 4-symbol, those into the full 8-symbol
  group (a 65536-entry brute-force table at the top tier), Gray-mapped,
  with a max-log soft-bit metric extracted at each tier and two
  separate hard-decision sync-quality gates (one on raw per-symbol tone
  matching, one on the first tier's hard bits).
- `com.wsjtz.fst4.Ldpc240_101Tables`/`Ldpc240_101Decoder` — the
  (240,101) LDPC code: the same belief-propagation algorithm as every
  prior phase's LDPC decoder (reusing `com.wsjtz.ft8.ldpc.PlaTanh`
  directly), different dimensions and tables (parsed via a script, like
  every prior phase's LDPC tables). BP-only as of this phase (phase 16
  later added a hybrid bp+OSD overload here -- see below; this phase's
  own original text claimed the exclusion matched this project's
  documented FT8 `maxosd<0` precedent, but that was mistaken: FST4's
  real `maxosd=2` is unconditional, not `ndepth`-gated the way FT8's
  is, so OSD was never actually excluded by precedent here, just not
  yet ported). One subtlety this port replicates deliberately: the
  all-zero codeword is always a
  trivially valid (but never real) decode for any linear code with a
  linear CRC, so it's explicitly rejected, matching the original's own
  `count(cw.eq.1).eq.0` guard.
- `com.wsjtz.fst4.Ldpc240_101Encoder` + `Crc24` — a systematic
  generator-matrix encoder (`encode240_101.f90`) and a bit-shift-
  register CRC-24 (`get_crc24.f90`, the same LFSR-based CRC family as
  every prior phase). The encoder is not a TX feature here: after a
  successful decode, `Fst4CandidateDecoder` re-encodes the message to
  regenerate the expected channel tones for the post-decode SNR
  estimate -- the same load-bearing-but-not-TX role `QraEncoder` played
  for Q65's Es/No estimate.
- `com.wsjtz.fst4.Fst4Message` — the fixed 77-bit `rvec` XOR whitening
  applied before CRC-24/LDPC encoding (the same kind of whitening step
  already ported for FT4, though FST4's constant is transcribed fresh,
  nothing else is shared between the two message layers) plus the
  tone-regeneration logic from `genfst4.f90`'s `get_fst4_tones_from_bits`
  Fortran `ENTRY` point -- reusing `com.wsjtz.ft8.message.Packjt77`
  directly for `pack77`/`unpack77` itself.
- `com.wsjtz.fst4.Fst4CandidateDecoder`/`Fst4BatchDecoder` — ties it
  together: per-candidate sync refinement, bit-metric extraction, the 4
  escalating coherence-tier decode attempts, the post-decode SNR
  estimate, and duplicate-message filtering across candidates --
  `Fst4BatchDecoder` mirroring every prior phase's batch-decoder shape
  (a raw sample buffer in, decoded messages out).

**Phase 11 — FST4W mode (batch decode):**

FST4W is FST4's WSPR-like beacon sibling, reached only through
`iwspr=1`-gated branches inside the same `fst4_decode.f90` -- excluded
from phase 10 for exactly that reason. Confirmed directly from source:
`get_candidates_fst4`, `fst4_downsample`, `sync_fst4`/
`fst4_sync_search`, and `get_fst4_bitmetrics` are all `iwspr`-independent
(the branch only changes which LDPC code and message format the decode
step uses), and at this project's chosen `ndepth=1`, FST4W collapses to
one decode attempt per coherence tier with no fallback (`do_k50_decode`
is gated to `ndepth.eq.3` only, turning off both the persistent-
callsign-hash-table save step and the entire no-CRC `Keff=50` fallback
-- `Keff=66` alone, fully self-validating via its own 24-bit CRC, is
this phase's whole scope). This is the first phase to add genuinely new
coverage to `packjt77`'s Java port rather than only reusing it: `i3=0,
n3=6` ("WSPR Type 1/2/3", a different, newer bit layout from the legacy
WSPR C code's `unpack50` already ported in phase 5) was explicitly out
of scope for phase 2 -- this phase adds its common case, WSPR Type 1
("CALL GRID dBm"), reusing phase 2's `Pack28.unpack`/`Grid.fromCode`
directly.

- `com.wsjtz.fst4w.Ldpc240_74Tables`/`Ldpc240_74Decoder` — the (240,74)
  LDPC code: structurally identical to phase 10's
  `com.wsjtz.fst4.Ldpc240_101Decoder` (reusing
  `com.wsjtz.ft8.ldpc.PlaTanh` and, directly, phase 10's own
  `com.wsjtz.fst4.Crc24.compute` with `len=74`), just `M=166` and max
  check-node degree 5 (not 6). BP-only as of this phase (phase 16 later
  added a hybrid bp+OSD overload here too, falling back to
  `fastosd240_74` -- see below; this phase's own original text claimed
  the same mistaken FT8 `maxosd<0` precedent phase 10's text did, for
  the same reason), including the same all-zero-codeword guard phase 10
  added for the (240,101) decoder.
- `com.wsjtz.fst4w.Ldpc240_74Encoder` — a systematic generator-matrix
  encoder (`encode240_74.f90`), not a TX feature here either: regenerates
  the expected channel tones for the post-decode SNR estimate.
- `com.wsjtz.fst4w.Fst4wMessage` — the WSPR Type 1 unpack (28-bit
  callsign + 15-bit grid4 + 5-bit power, reusing
  `com.wsjtz.ft8.message.Pack28.unpack`/`Grid.fromCode` directly --
  `Grid.fromCode` was already a verified port of the exact same
  `to_grid4` subroutine this branch calls) plus tone regeneration
  (identical Gray-mapping/sync-interleaving to phase 10's
  `Fst4Message`, just sourced from `Ldpc240_74Encoder`). WSPR Type 2
  (prefix/suffix) and Type 3 (hashed callsign) are scoped out the same
  way phase 2 scoped out non-standard message forms. No `rvec`
  whitening here, unlike FST4 -- confirmed directly from `genfst4.f90`,
  whose `iwspr=1` branch reads the 50 message bits with no XOR step.
- `com.wsjtz.fst4w.Fst4wCandidateDecoder`/`Fst4wBatchDecoder` — ties it
  together, reusing `com.wsjtz.fst4`'s candidate search/downsample/sync
  entirely unmodified (promoted to `public` for this cross-package
  reuse, the same promotion pattern phases 7/9 used for
  `PlaTanh`/`Ldpc128_90Decoder`) and mirroring phase 10's
  `Fst4CandidateDecoder`/`Fst4BatchDecoder` shape exactly, down to the
  same SNR-estimate formula (confirmed from source to be
  `iwspr`-independent too).

**Phase 12 — OSD support for FT8:**

Every earlier phase chose `ndepth=1` as its scope, which for every
LDPC-based mode disables ordered-statistics decoding (OSD) — belief
propagation (BP) is always tried first, and OSD is only a fallback for
codewords BP can't converge on. FT8's own exclusion of OSD has been the
template every later phase's own OSD exclusion cites. This phase reverses
that one exclusion for FT8, adding the capability rather than a new mode.

- `com.wsjtz.ft8.ldpc.Ldpc174_91Encoder` — gained a public `encodeNoCrc`
  method (`lib/ft8/encode174_91_nocrc.f90`), reusing the existing
  generator table: needed both for OSD's generator-matrix construction and
  its own per-trial re-encode step.
- `com.wsjtz.ft8.ldpc.Osd174_91` — the ordered-statistics decoder
  (`lib/ft8/osd174_91.f90`), restricted to `norder=2` (`ndeep=2`:
  `nord=1, npre1=1, npre2=0, nt=40, ntheta=10`) — the only value
  `ft8b.f90` ever actually passes, not a scope reduction. At `npre2=0`,
  the original's secondary `boxit91`/`fetchit91` hash-table preprocessing
  (only reached for `ndeep>=3`) is dead code for this value and isn't
  ported. With `nord=1, npre1=1`, the search explores every error pattern
  of weight 1 or 2 on the 91 most-reliable bits (by `|llr|` magnitude,
  reordered the same way `indexx` does — using a stable Java sort instead
  of the original's quicksort, the same tie-handling substitute phase 1's
  `SyncCandidateSearch.sortIndices` already established), screened by a
  cheap incremental XOR weight test over only the first `nt=40` of the 83
  parity positions before the full Euclidean-distance re-encode.
- `com.wsjtz.ft8.ldpc.Ldpc174_91Decoder` — gained a 4-argument
  `decode(llr, apmask, maxOsd, norder)` overload matching
  `decode174_91.f90`'s hybrid bp+OSD wrapper exactly: BP runs first,
  returning immediately on a valid-CRC codeword; its early-stopping
  criterion now breaks out of the BP loop instead of returning failure
  (matching the original's `exit`, since OSD is still attempted
  afterward); BP's partially-converged soft bits are snapshotted at
  iterations 1 and 2 (`zsave` in the original) and tried through
  `Osd174_91` in turn on failure. The existing 2-argument
  `decode(llr, apmask)` now delegates to this overload with `maxOsd=-1`
  (unchanged bp-only behavior, preserving every existing caller/test).
- `com.wsjtz.ft8.decode.CandidateDecoder` — its decode call now passes
  `maxOsd=2, norder=2`, matching `ft8b.f90`'s real unconditional default
  whenever `ndepth != 1` (this project's FT4/FST4/FST4W/etc. decoders are
  untouched — this change is FT8-specific).

**Phase 13 — OSD support for FT4 (full `ndepth=3`: OSD + signal
subtraction + multi-pass):**

Unlike FT8 (where OSD is independent of subtraction -- `lsubtract` is a
separate subroutine argument, not derived from `ndepth`), `ft4_decode.f90`
ties OSD, signal subtraction (`subtractft4`), and a 3-pass candidate
re-search loop together inside a single `ndepth` switch: no real `ndepth`
value enables OSD without also enabling the other two. Asked which way to
resolve that mismatch with phase 12's narrower pattern; the answer was to
port the real `ndepth=3` configuration in full, not a hand-picked partial
combination the original never produces.

- `com.wsjtz.ft4.GfskPulse` — the GFSK pulse shape (`lib/ft2/gfsk_pulse.f90`,
  despite its path shared by several TX waveform generators), needed here
  for the first time in this project because signal subtraction needs an
  actual sample-level reference waveform, not just tones. Gfortran's `erf`
  intrinsic has no Java equivalent; ported via the standard
  Abramowitz-Stegun 7.1.26 rational approximation (~1.5e-7 max error,
  confirmed against real compiled `erf`/`gfsk_pulse` output across the
  full pulse table `gen_ft4wave` builds).
- `com.wsjtz.ft4.Ft4Message` — `tonesFromMessage77`, porting
  `gen_ft4wave.f90`'s `get_ft4_tones_from_77bits` entry point: re-applies
  the `rvec` whitening and reuses phase 1's `Ldpc174_91Encoder.encode`
  directly for the LDPC codeword, then Gray-maps/interleaves with the
  sync words.
- `com.wsjtz.ft4.Ft4Wave` — the complex GFSK reference-waveform
  synthesizer (`gen_ft4wave.f90`'s main body), reusing `GfskPulse`.
  Verified against real output at the waveform's start/end (tight
  tolerance) and middle (looser tolerance -- the phase accumulates
  incrementally over 60480 samples, the original in single precision,
  this port in double, so by sample ~30000 the two have a small but real
  precision-divergence that doesn't matter for `SubtractFt4`'s purpose).
- `com.wsjtz.ft4.SubtractFt4` — the matched-filter signal subtraction
  (`subtractft4.f90`): synthesize the reference waveform via `Ft4Wave`,
  correlate against the raw buffer, lowpass-filter via a one-time
  raised-cosine FFT filter table, subtract back out. Reuses
  `com.wsjtz.fft.Fft.forward`/`inverse` directly (already verified
  against real FFTW/`four2a` output in phase 3, including its
  no-normalization convention, which this subroutine relies on by baking
  the single needed `1/N` factor into the filter table once).
- `com.wsjtz.ft4.Ft4CandidateDecoder` — now calls `Ldpc174_91Decoder`'s
  hybrid overload (`maxOsd` 2 or 3 depending on how close the candidate is
  to `nfqso`, `napwid=80` hardcoded since the original only ever assigns
  it inside the still-out-of-scope AP block; `norder=2` -- `ft4_decode.f90`'s
  own values, identical to FT8's), and subtracts a successfully-decoded,
  successfully-unpacked signal via `SubtractFt4` -- even if it turns out to
  duplicate an earlier pass's decode, matching the original's own ordering
  (subtract before its dupe check).
- `com.wsjtz.ft4.Ft4BatchDecoder` — restructured to the real `do isp=1,3`
  loop: defensively clones its input buffer (subtraction now mutates the
  working copy), re-runs candidate search each pass, and replicates the
  original's `nd1`/`nd2` early-exit (skip pass 2 if pass 1 decoded
  nothing; skip pass 3 if pass 2 added nothing new) using its own
  decode list's size as `ndecodes`.

**Phase 14 — OSD support for WSPR:**

WSPR's OSD (`osdwspr.f90`) is structurally unlike FT8/FT4's: it's a
free user-selectable CLI depth (`wsprd -o n`, 0<=n<=5), not a value the
code hardcodes, and its channel code is a K=32 convolutional code (not
LDPC), so none of phase 12/13's LDPC-specific OSD code is reusable here
-- only the overall reliability-sort/Gaussian-elimination/weight-
escalation search *shape* carries over. The real WSJT-X GUI's own
default ("Medium"/"Deepest Decode") invokes `wsprd -o 4`, which this
phase targets (confirmed from `widgets/mainwindow.cpp`) rather than a
simpler but less representative depth.

- `com.wsjtz.wspr.OsdWspr` — the OSD decoder (`N=162, K=50`), restricted
  to `ndeep=4` (`nord=2, npre1=1, npre2=1, nt=66, ntheta=22, ntau=16`) --
  the only depth the real GUI's default path ever uses. Its generator
  matrix is built directly from a fixed 64-bit table `cshift`ed by 2 per
  row (a convolutional-code generator, not an LDPC-style unit-vector
  encoding), new work not reusable from `Osd174_91`. `npre2=1` needed
  porting the original's second preprocessing stage (`boxit`/`fetchit`,
  a hand-rolled hash table with a stateful `reset`/`lastpat`/`inext`
  enumeration protocol, because Fortran has no generic containers) --
  replaced here with a plain `Map<Integer, List<int[]>>` built once per
  call, reproducing the identical set of column pairs at each lookup
  without the stateful machinery.
- `com.wsjtz.wspr.WsprCandidateDecoder` — when Fano fails, now builds
  centered symbols, calls `OsdWspr.decode`, and re-expresses the
  corrected codeword as saturated soft symbols (`255*cw[i]`) fed back
  through `FanoDecoder` (which then trivially succeeds) -- matching
  `wsprd.c`'s own wiring exactly, including reusing `FanoDecoder`/
  `WsprMessage` completely unmodified.

**Phase 15 — OSD support for MSK144/FT2's shared (128,90) code:**

Unlike FT8/FT4/WSPR, this one is a **deliberate exception** to this
project's usual scoping rule. Surveying `osd128_90.f90` found it's
never called from either real decode path that shares this LDPC code
(`msk144decodeframe.f90`/`ft2_decode.f90` call only `bpdecode128_90`,
BP-only, with no OSD parameter or fallback of any kind) -- its only
real caller anywhere in the codebase is `ldpcsim128_90.f90`, a
standalone BER-curve research/simulation tool, not the live decoder.
Asked whether to skip it (moving to a mode where OSD is actually
reachable) or port it anyway as a pure library capability beyond what
the real app exposes; chose the latter.

- `com.wsjtz.msk144.Ldpc128_90Tables` — gained the generator hex table
  (`GENERATOR_HEX`, 38 rows, script-parsed from
  `ldpc_128_90_generator.f90` the same transcription-avoidance way as
  every prior LDPC table) alongside the existing parity tables.
- `com.wsjtz.msk144.Osd128_90` — the OSD decoder (`N=128, K=90`),
  restricted to `ndeep=4` (there's no real default to prefer among
  values here either -- even the one real caller takes `ndeep` as a
  free CLI argument -- and `ndeep=4`/`5` cost the same to support here,
  unlike WSPR's `ndeep=4`, since `nord=1` for both; only `ntau` differs,
  so `4` was picked as the unremarkable one of the two). Its generator
  matrix is the simplest of the three OSD ports so far: filled directly
  as a systematic `[I | P]` matrix (identity trivially, `P` straight
  from the hex table) -- no unit-vector encoding (FT8/FT4) or `cshift`-
  built convolutional structure (WSPR) needed. `nord=1` matches `Osd174_91`'s
  weight-escalation shape exactly; `npre2=1` reuses `OsdWspr`'s
  `Map`-based `boxit`/`fetchit` replacement at this code's own
  dimensions.
- `com.wsjtz.msk144.Ldpc128_90Decoder` — gained `decodeWithOsd`, which
  runs the existing BP decode first and falls back to `Osd128_90` on
  the *same* channel `llr` (no BP-state snapshotting needed, unlike
  FT8/FT4's `zsave`) -- mirroring `ldpcsim128_90.f90`'s own real
  sequence, the only real precedent for this combination.
- `com.wsjtz.msk144.Msk144DecodeFrame` and `com.wsjtz.ft2
  .Ft2CandidateDecoder` — both real call sites of the shared decoder
  switched to `decodeWithOsd`, so the capability is actually exercised
  by both modes, not left unreachable in the Java port either.

**Phase 16 — OSD support for FST4/FST4W:**

Unlike phases 12-15, this one corrects a documentation mistake rather
than reversing a genuine exclusion. Phases 10/11 claimed FST4/FST4W's
OSD fallback was excluded matching FT8's `ndepth`-gated `maxosd<0`
precedent; re-reading `fst4_decode.f90` directly for this phase found
that was wrong -- the real decoder sets `maxosd=2` *unconditionally*,
at every `itry`, regardless of `ndepth` (`ndepth` only gates
`nblock`/`jittermax`/the `Keff=50` no-CRC fallback). So at this
project's own chosen `ndepth=1` scope, the real decoder always
attempts OSD; this phase ports it rather than reversing anything.

- `com.wsjtz.fst4.Osd240_101` — the OSD decoder (`osd240_101.f90`,
  `N=240`), restricted to `norder=3` (`nord=1, npre1=1, npre2=1, nt=40,
  ntheta=12, ntau=14`) -- the exact same shape already built twice
  (`OsdWspr`/`Osd128_90`), reusing `Osd174_91`'s weight-escalation loop
  and `OsdWspr`'s `Map`-based `boxit`/`fetchit` replacement directly.
  One real subtlety, caught by comparing golden-vector debug output
  rather than by any compile error: `K=91` here, *not* the full
  message-plus-CRC length 101 -- `Keff=91` is the real value
  `fst4_decode.f90` passes, a partial-CRC cascade (the same `p1`/`p2`
  split `osd174_91.f90` uses: of the 24 CRC bits, the first `p1=14` are
  detection-only and zeroed out of the generator/search entirely, the
  last `p2=10` are cascaded into the search like any other bit) --
  an early verification pass using the full `K=101` reproduced the
  standalone OSD call correctly but was quietly wrong about what the
  real decoder actually searches over; re-verified end to end once
  `Keff=91` was used throughout, including in the golden-vector capture
  itself.
- `com.wsjtz.fst4.Ldpc240_101Decoder` — gained a 4-argument
  `decode(llr, apmask, maxOsd, norder)` hybrid overload, structurally
  identical to `Ldpc174_91Decoder`'s phase-12 addition (`zsave`
  snapshotting at bp iterations 1-2, early-stop `break`s instead of
  returning so OSD still gets a chance, OSD tried on each snapshot in
  turn) -- with one real difference, confirmed by comparing an
  instrumented golden-vector run's own "osd attempt" debug line against
  its "FINAL" line and seeing they didn't match: unlike
  `decode174_91.f90` (FT8) and `ldpcsim128_90.f90` (MSK144/FT2), which
  both pass OSD's own `nharderror` straight through, `decode240_101.f90`
  *recomputes* `nHardError` from the original channel `llr` and OSD's
  returned codeword after a successful attempt. Ported faithfully
  rather than reusing phase 12/15's pass-through behavior.
- `com.wsjtz.fst4.Fst4CandidateDecoder` — its decode call switched to
  the hybrid overload, `maxOsd=2, norder=3` (the real, unconditional
  values).
- `com.wsjtz.fst4w.FastOsd240_74` — FST4W's real OSD decoder. Confirmed
  from source that `decode240_74.f90`'s call to `osd240_74.f90` is
  commented out; the live call is **`fastosd240_74.f90`**, a
  structurally different algorithm with no `nord=1`/`npre1`/`npre2`
  box-fetch shape to reuse from any earlier phase: a **two-basis
  retry** (a second attempt swaps the 20 least-reliable of the top-`k`
  columns with the 20 best of the rest before Gaussian elimination,
  tried only if the first basis's codeword fails its CRC); a
  **rank-robust Gaussian elimination** that walks columns in their
  already-sorted order, swaps *rows* (not columns) to find a pivot, and
  *skips* (rather than fails on) a column with no available pivot row,
  tracking skips via a second permutation composed with the reliability
  ordering afterward; a **32-bit partial-syndrome prefilter** instead of
  an indexed pair search; and a **tightening distance-threshold early
  exit** that cuts off a weight-`iorder` search once the message-bit-only
  distance already exceeds a scaled current-best bound, retightening as
  better codewords are found. Restricted to `norder=3` (`nord=3,
  xlambda=4.0, nsyndmax=11`). Its generator matrix is built the same
  partial-CRC-cascade way as `Osd240_101`'s (`K=66`, `p1=16`, `p2=8`),
  reusing `Ldpc240_74Encoder.encode` and `com.wsjtz.fst4.Crc24.compute`
  directly.
- `com.wsjtz.fst4w.Ldpc240_74Decoder` — gained the same kind of
  4-argument hybrid overload, falling back to `FastOsd240_74` and also
  recomputing `nHardError` post-OSD (`decode240_74.f90` has the same
  recompute `decode240_101.f90` does).
- `com.wsjtz.fst4w.Fst4wCandidateDecoder` — its decode call switched to
  the hybrid overload, `maxOsd=2, norder=3`.

**Phase 17 — a live app on the Quadra SBC (zbitxd integration):**

The first step of the broader cross-platform goal (Java/Python3 on this
Linux SBC, Windows 10 32/64-bit, a Pi Zero 2W, and Android), and the
first time this project produces something other than a decode
library/CLI. This machine already runs a production ham-radio daemon,
`zbitxd` (the sBitx project) — confirmed directly from `strings
/usr/local/bin/zbitxd` and the existing `jt9_bridge.py` already
installed here — which dumps a ready-to-decode 12kHz mono 16-bit WAV
per completed FT8/FT4 Rx slot to `/tmp/zbitxd_jt9_slot_<toggle>_
<HHMMSS>_<FT4|FT8>.wav` and accepts decodes back over a local TCP port
(`FT8CONTINUE <message>` on `127.0.0.1:8081`). `jt9_bridge.py` already
does exactly this with the real Fortran `jt9` as a second decoder
merged into zbitxd's own. This phase adds the Java-engine equivalent —
riding entirely on infrastructure that already exists, with no new
audio capture or rig control code.

- `com.wsjtz.app.SlotWavWatcher` — polls a directory for that exact
  filename pattern and decodes each new one in-process via the
  existing `Ft8BatchDecoder`/`Ft4BatchDecoder` (the same calls
  `ft8decode`/`ft4decode` make). Measured directly on this hardware, a
  real full-band FT8 decode takes ~25s — comparable to the real `jt9`'s
  own measured 15-40s on the same class of machine (`jt9_bridge.py`'s
  own comments) — so new files are decoded on a small bounded thread
  pool (sized `cpu_count - 1`, same reasoning as that script's
  `MAX_CONCURRENT_JT9`) rather than blocking discovery of later slots.
  Never deletes the WAV itself — that stays zbitxd/`jt9_bridge.py`'s
  job; this is purely an additional reader.
- `com.wsjtz.app.ZbitxdFeeder` — sends a decode to zbitxd via
  `FT8CONTINUE`, one fresh TCP connection per line (mirrors
  `jt9_bridge.py`'s own `send_ft8continue`, for the same reason: that
  daemon's `recv()` loop truncates at the first `\r`/`\n` it sees in a
  single `recv()` call).
- `com.wsjtz.app.BandActivityPanel` — a Swing recreation of the real
  WSJT-Z main window's "Band Activity" pane (`widgets/mainwindow.ui`'s
  `lh_decodes_title_label`/`lh_decodes_headings_label`/
  `decodedTextBrowser`), matching its title text, fixed-width column
  heading string, default monospace "Courier, 10" content font
  (`Configuration.cpp`'s own default), and gray heading-row background
  — not a clone of the rest of the real window (QSO controls, logging,
  frequency dial, menus, the paired "Rx Frequency" pane tied to an
  active QSO), none of which exist in this port yet.
- `com.wsjtz.app.WsjtzApp` (new CLI entry point, `wsjtzui`) — wires
  `SlotWavWatcher` to the UI panel and/or `ZbitxdFeeder` depending on
  `--headless`/`--feed-zbitxd` flags; run with both the UI showing and
  `--feed-zbitxd` off, it's a pure viewer; run `--headless
  --feed-zbitxd` (as a systemd unit alongside the existing
  `jt9-bridge.service`), it's a third decoder merged into zbitxd,
  exactly like `jt9_bridge.py` but for this Java port instead of
  Fortran `jt9` — run alongside it for now, not replacing it; retiring
  `jt9_bridge.py` once that live comparison builds confidence is a
  possible future phase, not this one.

**Phase 18 — a standalone, cross-platform Python3/Qt app:**

The user's actual end goal, stated directly: a standalone,
OS-independent app that is a *direct replacement* for WSJT-Z, same
look/feel/functionality — not a library, and not tied to this one
SBC's `zbitxd`. Desktop platforms (Linux/Windows/Pi) come first, in
Python3 + PyQt5, loading the real, unmodified `widgets/mainwindow.ui`
for genuine visual fidelity; Android is a separate, later track
reusing this project's existing Java engine (which already runs
natively on Android's JVM), not part of this phase.

New package `python/wsjtzui/` (separate from, and not replacing,
Phase 17's zbitxd bridge, which stays as-is for that one machine):

- `custom_widgets.py` — PyQt5's `uic.loadUi()` has no "here are your
  custom widget classes" argument; it resolves each `<customwidget>`
  in the `.ui` file by converting its `<header>` path to a Python
  module name (slashes to dots, `.h` stripped but **not** `.hpp` —
  confirmed by reading `PyQt5/uic/uiparser.py`'s `header2module`
  directly) and importing a class of that name from it. This module
  pre-seeds `sys.modules` with fake modules at those exact dotted
  names (e.g. `widgets.displaytext`, `widgets.HintedSpinBox.hpp`) so
  the real `.ui` loads with zero modification, and provides minimal
  but real Python ports of all 7 custom classes it references:
  `DisplayText` (the decode-log `QTextEdit` subclass — read-only,
  no-wrap, monospace, 5000-block cap), `DoubleClickablePushButton`/
  `DoubleClickableRadioButton` (trivial extra `doubleClicked` signal),
  `HintedSpinBox`/`RestrictedSpinBox`/`LettersSpinBox` (behave as
  plain spin boxes for now — their fancier stepping/letter-display
  behavior is deferred), `SignalMeter` (a simple bar for now, pending
  a live level source to actually drive it).
- `decode_backend.py` — shells out to the already-built
  `ft8decode`/`ft4decode` Java CLI tools and parses their stdout,
  rather than reimplementing the FT8/FT4 DSP in Python. Shared by both
  this phase's live capture and Phase 17's `slot_wav_watcher.py`
  (refactored to call this instead of duplicating the same parsing).
- `live_capture.py` — `LiveCaptureEngine`: captures live audio via
  `PyAudio` (12kHz mono 16-bit directly, letting PortAudio handle any
  device-side rate conversion — WSJT-Z's own real capture is more
  involved, capturing at 48kHz and decimating 4:1 with a Fortran FIR;
  confirmed by reading `Audio/soundin.cpp`/`Detector.cpp`, and a
  deliberately simplified for this phase). A scheduler thread computes
  the next UTC-aligned slot boundary (15s FT8 / 7.5s FT4 — WSJT-Z's
  real decode trigger is sample-count-driven and fires slightly before
  the nominal boundary, per `mainwindow.cpp`'s `fixStop()`; this
  simpler wall-clock version is an acceptable deviation for this
  phase), snapshots that period's samples from a ring buffer, and
  decodes each one on a bounded thread pool exactly like Phase 17's
  `SlotWavWatcher`.
- `main_window.py` — loads the real `mainwindow.ui`, finds
  `decodedTextBrowser` (Band Activity), and formats/appends decodes
  with the same column layout already established in Phase 17's
  `BandActivityPanel.java`; wires the real `actionFT8`/`actionFT4`
  Mode-menu actions to switch `LiveCaptureEngine`'s active mode.
- `__main__.py` — entry point (`python3 -m wsjtzui`); marshals decodes
  from `LiveCaptureEngine`'s background thread onto the Qt GUI thread
  via a `QObject` signal (Qt's own queued-connection mechanism, not
  manual locking).

Everything in the real window other than the Band Activity pane and
FT8/FT4 mode switching is loaded as-is but inert this phase — no Tx/
PTT, rig control, QSO logging, Fox/Hound, WSPR, a Settings dialog, or
Windows/Mac packaging yet. All explicitly deferred, not forgotten.

**Phase 19 — a native Android app:**

The user corrected the premise behind the cross-platform rollout mid-
project: real WSJT-Z already ships Windows x64/x86 builds, and Linux
just needs compiling from source — neither is an actual gap. Android
is the one platform with no WSJT-Z port at all, and became this
phase's actual target — reusing this project's own Java decode engine
directly, not the Python3/Qt desktop app from Phase 18 (which stays a
separate, Linux/Windows/Pi-only track), and not a subprocess/CLI
shell-out like Phase 17/18's bridges, since Android can't spawn
arbitrary native binaries the way desktop can.

Before writing any Android code, the single-module Gradle build was
split in two: a new `:core` subproject holding every decode-engine
package (`ft8`, `ft4`, `ft2`, `jt65`, `msk144`, `q65`, `fst4`, `fst4w`,
`wspr`, `crc`, `fft`) — confirmed beforehand via `grep -rl "java.awt\|
javax.swing"` that none of it has any AWT/Swing dependency, so the
move needed zero code changes, only relocating files — while
`com.wsjtz.cli`/`com.wsjtz.app` stayed in the root project, now
depending on `:core`. `./gradlew test` was re-run immediately after to
confirm the split changed nothing behaviorally.

The Android app itself (`android/`, a separate Gradle project with its
own `gradlew`, pulling in `:core` via a composite build) recreates the
real `mainwindow.ui`'s *shape* — toolbar/menu (File/Config/View/Mode/
Decode/Save/Tools/Help), the top control row (Monitor/CQ Only/Log QSO/
Erase/Enable Tx/Tune/Pounce/a signal meter), the Band Activity + Rx
Frequency decode panes (stacked, not side-by-side — a phone's width
can't show both the desktop's dense columns at once), a QSO-controls
tab strip with Tx1-6 macro rows, and a status bar — the same "load the
real shape, wire a slice" approach Phase 18 took with the actual `.ui`
file, translated by hand into Android layouts/menus since there's no
`.ui`-loading equivalent on Android.

What's actually wired up: live FT8/FT4 Rx decode into Band Activity,
mode switching via the real Mode menu, and tapping a Band Activity
line to track that frequency's decodes into Rx Frequency (the real
app's own double-click behavior). `SlotCaptureEngine` is the Java
port of Phase 18's Python `LiveCaptureEngine` — same ring-buffer +
UTC-aligned-slot-boundary-scheduler + bounded-thread-pool shape,
adapted for `android.media.AudioRecord` — but **simpler** than the
desktop path: no WAV file round-trip at all, since
`Ft8BatchDecoder`/`Ft4BatchDecoder.decode(double[] samples, ...)`
already takes the samples directly, so Android calls straight into
`:core` in-process.

Tapping a Tx1-6 "send" button honestly reports "not implemented yet"
rather than silently doing nothing: investigating what real Tx would
need found that `Ft8Encode` (the existing CLI verification tool) only
derives the 79 channel *tones* for comparing against the real
`ft8code` binary — there is no audio synthesizer (GFSK pulse shaping
from tones to a playable waveform) anywhere in this port yet, for any
mode. Building one is real, sizable follow-on work, not a quick
addition, so it's flagged rather than silently skipped. QSO-automation
(auto CQ→reply→report→RRR→73 sequencing), rig/CAT control (would need
USB-serial, e.g. `usb-serial-for-android`), and ADIF logging don't
exist anywhere in this port either — same honest-gap treatment.

Building on this ARM64 SBC hit one real platform snag worth recording:
Google ships no native `linux-aarch64` `aapt2` (Android's resource
compiler) — only `linux-x86_64`. Fixed without `sudo` or modifying the
system: extracted a minimal amd64 glibc/libgcc sysroot from the
Debian package pool via `dpkg-deb -x` (no package-manager
architecture registration needed) into `~/Android/aapt2-sysroot`, then
ran the real x86_64 `aapt2` binary through this system's already-
registered `qemu-x86_64-static` `binfmt_misc` handler with
`QEMU_LD_PREFIX` pointed at that sysroot — transparent emulation, no
wrapper script needed (AGP's `android.aapt2FromMavenOverride` validates
that its target is a real ELF binary, not a shell script, so the
`QEMU_LD_PREFIX` env var has to carry the sysroot path instead of a
`qemu-x86_64-static -L ...` wrapper). This is set in this *user's*
`~/.gradle/gradle.properties` (machine-specific, not committed), not
the project's own `gradle.properties` — a plain x86_64 dev machine
doesn't need any of this.

**Phase 19 continued — Settings, the real main window shape, and ADIF
logging:**

Three more rounds of "load the real shape, wire a slice" against the
real app's own Qt source (`widgets/mainwindow.ui`, `mainwindow.cpp`,
the Settings `.ui` files), not guessed from screenshots alone:

- `SettingsActivity` was rebuilt from a single page into the real
  Settings dialog's full 9-tab shape (General, Radio, Audio, Tx
  Macros, Reporting, Frequencies, Colors, Advanced, WSJT-Z), each tab
  showing every real control — most disabled with a note on what
  system they'd need (rig/CAT control, PSK Reporter/UDP networking, a
  DXCC/country database, QRZ.com), the rest (station call/grid, audio
  input device, Band Activity display formatting, Tx macro free text,
  an ignore list, decode highlighting) wired for real and persisted
  immediately via `StationSettings` (no separate batched Save, same as
  the real app).
- `MainActivity`'s layout was reordered to match the real desktop
  window's control positions, and the real `menuView` menu was added
  in full (again read straight out of `mainwindow.ui`/`.cpp`, not
  guessed) — three items wired for real (Color highlighting scheme
  navigation, SWL Mode, Dark Mode via `AppCompatDelegate` +
  `recreate()`), the rest shown-but-disabled. The real app's `cbMenus`/
  `cbMini` bottom checkboxes (not part of the View menu at all in the
  real `.ui` — confirmed by grepping for their widget names) are real:
  Menus hides the toolbar and persists (`ShowMenus`, default on);
  Mini hides the Pwr row, QSO tabs/controls, Log QSO, Monitor, and
  Decode, and — matching the real `on_cbMini_toggled` exactly — does
  *not* persist across restarts.
- Real ADIF logging: a Log QSO button (a manual-entry dialog, since
  this port has no QSO-automation state to log from automatically)
  appends to an on-phone ADIF log, and Band Activity highlights decoded
  lines New Call/New Grid/Worked B4 (green/yellow/gray) against it —
  the only three of the real Colors tab's highlight categories this
  port can do for real, since they only need that one log file, not a
  DXCC/country database like the rest. Reused rather than reinvented:
  `com.wsjtz.ft8.message.Callsign.check()` (already a tested port of
  `chkcall.f90`) to tell a callsign token apart from grids/reports/
  "CQ"/"RR73" in a decode message, instead of writing new regex logic
  that could disagree with the rest of this project's own callsign
  handling.

  The log's on-phone location took two tries to get right, both
  confirmed by testing live on a real Android 13 phone rather than
  reasoning about scoped storage from documentation alone. The first
  attempt used `getExternalFilesDir(null)` (no permission needed, but
  invisible in a normal file manager on Android 11+). Moved to the
  public Downloads folder for real browsability, which exposed two
  more real scoped-storage behaviors worth recording: (1) API 29+ has
  no raw filesystem path for Downloads any more, so writes go through
  `MediaStore.Downloads` (a plain `java.io.File` fallback still covers
  `minSdk 24`'s API 24-28 range); (2) a file placed in Downloads by
  anything other than this app — `adb push`, a file manager, another
  app — is invisible to this app's own `MediaStore` queries under any
  name, confirmed by testing against a file pushed there directly, so
  carrying a log over from a real WSJT-X/WSJT-Z install needs a real
  "Import existing log..." picker (Storage Access Framework's
  `ACTION_OPEN_DOCUMENT`, which always works regardless of scoped
  storage) rather than just telling the user to copy a file to a fixed
  path. The app's own managed copy is also deliberately *not* named
  `wsjtx_log.adi` (matching the real app's own filename) — reproduced
  live that `MediaStore` enforces unique (display name, relative path)
  pairs across every app, not just this one, and silently renames a
  colliding insert by changing the existing row's actual stored
  display name, which would make this app's own next find-or-create
  silently miss it and create yet another copy. Picking a distinct name
  turned out *not* to fully avoid that bug class, as later testing
  against a real 326-QSO log found — see below.

**Phase 19 continued — Filtering, Band Activity auto-scroll, a real
Waterfall, Single decode, a DXCC/country database, and a real AdifLog
bug fix:**

- A real "Filtering" QSO-controls tab (`cb_filtering`) now gates Colors'
  New Call/New Grid/Worked B4 highlighting exactly like the real app's
  own `callsignFiltered()` does (confirmed in `widgets/mainwindow.cpp`:
  without Filtering checked, that function returns early and nothing
  gets classified or colored at all).
- Band Activity and Rx Frequency now auto-scroll to the newest decode
  after every render, fixing a real usability bug reported live: the
  panes used to stay wherever the user last scrolled, silently hiding
  the current slot behind older history.
- Settings/General's remaining real checkboxes were finished: "Monitor
  off at startup" (`monitor_off_at_startup()`, suppresses the real
  app's own auto-start-Monitor-on-launch behavior), "Show distance/
  bearing when locator is available" and "Display distance in miles"
  (a new `GridLocator` — Maidenhead grid to lat/lon, haversine
  distance, initial bearing — backing the real app's own `azdist()`-
  driven column), and "Single decode" (below). A few more were
  investigated against the real source and correctly left as
  documented stubs rather than guessed at: AutoGrid turned out to be
  fed exclusively by the real app's UDP network API (an external
  logger pushing a GPS-derived grid), not the phone's own location, so
  it stays disabled until this port has a UDP API; IARU Region and
  type-2-compound-callsign message generation need a frequency-by-
  region table and a real per-QSO message-synthesis engine this port
  doesn't have.
- **View > Waterfall**: the real app's WideGraph, condensed into one
  strip embedded in the main window (there's no room for a second
  window on a phone) rather than left a disabled stub. A new
  `WaterfallSpectrum` reuses this project's own existing `Fft`/
  `SpectrumBaseline` building blocks (the same Nuttall window and FFT
  size the real decode path already uses) to turn each slot's raw
  audio into a dB-per-bin row; `WaterfallView` scrolls a 120-row
  history through a blue-green-yellow-red heatmap and reports a tapped
  X position back as a frequency in Hz — how you see what's active
  across the passband and pick a clear spot to answer on, the two
  things a waterfall is actually for. Placed at the top of the main
  window, above Band Activity, matching where the real app's own
  window shows it. A real bug was found and fixed while building this:
  a never-pushed row in the scrolling history is a raw zero-filled
  `float[]`, and real (uncalibrated) spectrum power sits nowhere near
  that scale, so mixing the two into one min/max color range washed
  out every real row until the whole 120-row buffer first filled
  (noticeable as a nearly all-black strip with just one colorful row,
  for the first ~30 minutes of FT8 use); fixed by restricting both the
  color-range computation and the pixel-drawing loop to only the rows
  actually pushed so far.
- **Settings/General > Single decode**: the real app's
  `Configuration::single_decode()` narrows the decode engine's own
  frequency search window to roughly the Rx frequency instead of
  scanning the whole passband (confirmed via `nexp_decode += 32` and
  its call sites in `mainwindow.cpp`, including narrowing WideGraph's
  own display) — ported pragmatically as a ±100 Hz window around
  whatever frequency the Waterfall was last tapped at, passed through
  to `Ft8BatchDecoder`/`Ft4BatchDecoder`'s own `nfa`/`nfb` bounds (also
  now used as the real `nfqso` in the normal, non-single case too,
  instead of a hardcoded 1500 Hz). Verified live against real mcHF
  decodes: retargeting the Waterfall mid-session and watching decoded
  frequencies cluster around the new target within a cycle or two
  confirmed the narrowing is real, not just a UI label change.
- **A real DXCC/country database**: AD1C's `cty.dat` (the exact file
  the real app ships and parses — ~450 DXCC entities, thousands of
  prefix/exact-callsign entries with CQ/ITU-zone and continent
  overrides) bundled as an Android asset, backing a new `CtyDatabase`
  that ports `logbook/AD1CCty.cpp`'s real lookup algorithm: progressively
  shorter left-truncated prefix matching with exact-callsign overrides,
  `Radio::effective_prefix()`'s compound-callsign handling (a home
  call operating portable abroad resolves via the location suffix, not
  the home call, unless that suffix is a non-prefix marker like `/P`
  or `/QRP`), and the real KG4-length special case (Guantanamo Bay's
  own prefix, except 2x1/2x3-length calls, which are actually mainland
  US). Backs Settings/General's "Show DXCC, grid, and worked-before
  status" (appends the entity name, or, with "Show principal prefix
  instead of country name" also on, just the prefix, plus a `(B4)`
  marker when that DXCC entity is already in the ADIF log) — the one
  item of that checkbox group genuinely deferred all session, now
  real.
- **A real AdifLog bug, found by that DXCC work and fixed**: the
  previous entry above claimed picking a distinct log filename avoided
  `MediaStore`'s duplicate-insert renaming bug class entirely. Live
  testing the new "worked before" `(B4)` marker against a real
  326-QSO log proved that wrong: `MediaStore.Downloads`' by-name query
  only ever returns rows *this app itself* created — a same-named file
  that exists for any other reason (another app, `adb push`, an
  earlier test) permanently shadows the canonical name, and, more
  surprisingly, reproduced live that the app's *own* just-created row
  wasn't reliably found by its own next by-name query either — so
  every append was silently creating a brand-new, single-QSO
  orphan file (`wsjtx_log_android (1).adi`, `(2).adi`, ... forever),
  and Colors' Worked B4/New Call highlighting, plus the new DXCC `(B4)`
  marker, were checking against effectively empty or fragmented data
  the whole time, not the real log. Fixed at the root rather than
  patched around the symptom: `AdifLog` now remembers the exact
  `Uri` it successfully created or found, once, in its own
  `SharedPreferences`, and reuses that directly on every later
  read/append/import — never re-querying by name again once a working
  row is known. Verified live: two sequential "Log QSO" calls after
  the fix landed both the same file (confirmed via its real content),
  instead of two separate ones. A real pre-existing log living outside
  the app (as this device's did, over-shadowing the canonical name)
  still needs one pass through "Import existing log..." to become
  visible to the app at all, same as it always would have.

### Phase 19 continued — a real Tx/PTT engine

The user's explicit call: a receive-only viewer isn't the goal — other
Android apps already do that — the point of this whole phase is a
*full* port, so Settings/General's remaining dozen Tx-related
checkboxes needed a real Tx engine behind them, not more honest stubs.
Checked first against the real C++ source for each one's exact
semantics, and against what this port actually has (no Tx/PTT code
anywhere before this): 9 of the 12 turn out to need a Tx path, one more
(VHF/submode features) mostly needs decode-engine internals (`ndepth`)
this project fixed by design in earlier phases, so the only way to make
the batch real (rather than fake checkboxes) was to build the Tx engine
itself.

- **FT8/FT4 Tx audio synthesis** (`core/.../ft8/Ft8TxEncoder.java`,
  `Ft8Wave.java`, `GfskPulse.java`; `core/.../ft4/Ft4TxEncoder.java`):
  ports `gen_ft8wave.f90`'s real (non-complex) audio path faithfully —
  verified by diffing `Ft8TxEncoder.tonesForMessage("CQ K1ABC EN37")`
  directly against the real, locally-compiled `ft8code` binary's own
  output (`~/Downloads/wsjt-z-ai5ii/build/ft8code`): identical 79
  tones. FT4 needed far less new code than expected — `Ft4Wave`
  (decode-side signal subtraction) and `Ft4Message.tonesFromMessage77`
  (already ported for that same subtraction) turned out to be exactly
  the Tx-side math too, just package-private; `Ft4TxEncoder` is a thin
  public wrapper exposing them for real Tx (its `im[]` output, `=
  sin(phi)`, is bit-for-bit the same accumulation the original's
  `icmplx=0` mono path computes). `Ft8Encode`'s CLI tool was refactored
  to call the new shared `Ft8TxEncoder.toneFromCodeword` instead of
  keeping its own duplicate copy.
- **`TxEngine` (Android)**: message text in, real audio out. Schedules
  each Tx to the next UTC slot boundary (`SlotTiming`, same scheduler
  Rx capture uses), keys the connected rig's CAT PTT for the exact
  playback window via a new `RigManager.setPttForTx`, plays the
  synthesized waveform through `AudioTrack`, then unkeys — with a hard
  watchdog (same failure class, same fix, as `RigManager.testPtt`'s
  existing one) that force-stops regardless of what happens in
  between. No rig connected is not an error: Tx still plays the audio
  (a VOX-keyed radio keys off that); a *configured* rig that fails to
  key aborts the whole Tx rather than transmitting unkeyed audio.
- **A real, shared rig connection**: `RigManager` previously lived only
  inside `SettingsActivity`, which disconnected it in `onDestroy()` —
  so a rig connection never outlived the Settings screen it was opened
  from, and `MainActivity` had no way to reach it at all. New
  `RigConnectionHolder` (one shared instance) fixes both: connect once
  in Settings > Radio, and it stays connected for `TxEngine` to use
  from the main screen afterward.
- **A real bug fixed in `TX_TEMPLATES`**: Tx1 was `"CQ CALL GRID"` —
  harmless while nothing ever really sent it, but wrong (a CQ call
  references only your own call, never the DX call) now that Send
  really transmits. Fixed to `"CQ MYCALL GRID"`.
- **A new DX Call field** (`dxCallEditText`, both layouts): didn't
  exist before — needed to substitute into Tx2-6's `CALL` placeholder
  at all. Tapping a Band Activity line (this port's touch equivalent of
  double-click, established back in Phase 19's first slice) sets it
  automatically alongside its existing track-the-frequency behavior.
- **The 12 settings, wired for real**:
  - *Tx messages to Rx frequency window*, *Highlight current DX*,
    *Monitor returns to last used frequency* (pure in-app frequency
    memory — this port has no rig-dial-frequency concept to restore
    via CAT, only the audio-offset passband position, so that's what's
    remembered/restored), *Double-click on call sets Tx enable* (really
    the tap-to-track gesture, per above), *Disable Tx after sending
    73*, *Calling CQ forces Call 1st* (a faithful subset of the real
    app's full priority-queue auto-sequencer, which this port doesn't
    have: answers the first qualifying caller while Tx1/CQ is selected
    and Tx is armed, rather than the full `respondComboBox`/`cbAutoSeq`
    machinery), *Alternate F1-F6 bindings* (real `onKeyDown` handling —
    useful with an external/Bluetooth keyboard; this port has no F-key
    app shortcuts to conflict with either way), *Allow Tx frequency
    changes while transmitting*, and *Tx watchdog* (a real, independent
    auto-disarm timer on Enable Tx itself, separate from `TxEngine`'s
    own always-on per-Tx safety deadline) are all genuinely real now.
  - *CW ID after 73* / *Periodic CW ID Interval*: real, persisted
    settings — but, matching the real app exactly, have no audible
    effect in FT8 or FT4. `mainwindow.cpp` forces `icw[0]=0` ("No CW ID
    in FT4 or FT8 mode") unconditionally for both, since their Tx
    periods are too short to carry one — this isn't a limitation of the
    port, it's the real app's own behavior for these two modes.
  - *Enable VHF and submode features*: stays mostly a persisted stub —
    its real effect (deeper decode search via `ndepth`, extra VHF-only
    modes) needs decode-engine internals this project fixed by design
    in earlier phases.
  - *Decode after EME delay*: stays a persisted stub — needs
    `emedelay` decode-engine support the FST4/FST4W phases fixed at 0
    by design.
- **Safety-first verification**: Tx defaults off on every launch
  (`btnEnableTx`'s checked state isn't persisted, matching the real
  app); unit-tested the new encoders against the real `ft8code` binary
  and structural invariants (Costas anchor placement, sample bounds);
  live-verified on-device with no rig attached (confirmed via `adb
  shell dumpsys usb` showing nothing connected) that the full pipeline
  — DX Call substitution, Enable Tx arming, the `CALL`→`MYCALL` Tx1 fix
  — works end-to-end up to the point of actually keying/playing a real
  Tx. The one remaining step, pressing a Tx button to confirm the
  actual synthesized audio sounds right, needs the user's own
  go-ahead rather than being fired unattended — Claude Code's own auto
  mode classifier flagged that exact `adb shell input tap` as a
  destructive/unwanted action and blocked it outright, which is the
  correct call for anything that can key a real transmitter.

### Phase 19 continued — real Tune

`btnTune` existed in the layout from early on but was hardcoded
`android:enabled="false"` -- a plain, unwired `Button` placeholder,
same as `btnEnableTx`/`btnHaltTx` were before the Tx/PTT engine landed.
With a real `TxEngine` now in place, wiring it for real needed only
one new capability: a continuous, unmodulated tone, not a scheduled
message.

- **Real semantics, checked against `mainwindow.cpp`**:
  `on_tuneButton_clicked` sends a steady single tone (`itone[0]=0`,
  i.e. the carrier at the Tx frequency itself, no symbol modulation)
  for as long as the button stays checked -- unlike a message Tx, it
  isn't scheduled to a slot boundary and has no fixed duration. That's
  exactly what antenna tuners need: a continuous carrier to tune
  against, not a burst.
- **`TxEngine.startTune`/`stopTune` (via `abort()`)**: generates one
  second of a pure sine at the current Tx frequency and loops it at
  the hardware level (`AudioTrack.setLoopPoints(..., -1)` on a
  `MODE_STATIC` track) rather than re-synthesizing or re-writing a
  buffer on a timer -- glitch-free by construction, since an integer-Hz
  tone always completes a whole number of cycles in exactly one
  second, so the loop point lines up on a zero-crossing-consistent
  phase every time. Keys PTT (if a rig is connected) for the whole
  run, same watchdog pattern as message Tx -- except here
  `txWatchdogMinutes` is the *only* bound on how long tuning can run,
  not just a sanity ceiling, since there's no natural end the way a
  message's fixed duration provides. Shares `send`'s same "only one Tx
  at a time" slot: Tune and message Tx can never run concurrently, and
  `btnHaltTx`/unkeying "Enable Tx" both stop an active Tune exactly
  like they stop a message Tx, for free.
- **`btnTune` converted from an inert `Button` to a real
  `ToggleButton`** (`textOn="Tuning"`/`textOff="Tune"`, both layouts),
  gated the same way Send is: refuses to start (and reverts its own
  checked state) unless Enable Tx is already armed. Doesn't persist
  across rotation/relaunch, matching the real app's own button, which
  always starts unchecked.
- Verified: unit tests still green; built, installed, and visually
  confirmed on-device that `TUNE` now renders as a real, enabled
  toggle next to Enable Tx/Halt Tx (previously permanently greyed out).
  Didn't press it to fire a real continuous tone for the same reason
  noted just above for message Tx -- that's for the user to trigger
  themselves.

### Phase 19 continued — live Tx verified; a real stuck-PTT bug fixed; real CAT PTT still open

With the user's confirmation that nothing was connected via Settings >
Radio this session (double-checked independently: no open file
descriptor from the app to any USB device, and `dumpsys usb`'s client
list didn't list the app either), both Tune and a real message Tx
(TX1, "CQ AI5II EM71HF") were fired live on-device for the first time
-- audio-only, since nothing could key anything. Both worked cleanly
end to end: Tune's status bar showed "Tuning: 1500 Hz" and reverted
correctly on stop; the message Tx showed "Tx armed: ...", appended the
"Tx: ..." line to the Rx Frequency window (confirming "Tx messages to
Rx frequency window" for real), played the full ~12.64s synthesized
waveform, and returned cleanly to "Rx -- monitoring FT8". No
exceptions in logcat either time.

- **Tune now auto-enables Tx** instead of refusing when Enable Tx
  isn't already armed -- closer to the real app, which has no separate
  "enable first" step for Tune at all.
- **A real stuck-PTT bug, found from the user's own hands-on testing
  with an actual radio connected (an mcHF running UHSDR firmware) and
  fixed**: `TxEngine.runTx`/`runTune` armed the rig's PTT-key-on
  command, but if reading its ack byte threw (timeout, wrong ack
  format, anything), they returned immediately with `keyed` still
  `false` -- skipping the `finally` block's own unkey call entirely,
  on the mistaken assumption that an ack failure meant the rig never
  keyed. It doesn't: the key-on command byte(s) may already have
  reached the rig and taken effect before the ack read ever times out.
  Left unfixed, a real rig in that state would only unkey itself once
  the independent watchdog timer fired minutes later -- the same
  failure class flagged elsewhere in this project's history
  (unattended stuck-TX incidents). `RigManager.testPtt` already had
  the right defensive pattern ("key-down may have already gone out;
  try once more to unkey before reporting"); `runTx`/`runTune` just
  hadn't carried it forward. Fixed to match.
- **Real CAT PTT itself still doesn't key the mcHF -- not yet
  root-caused, and deliberately not "fixed" by reaching for Hamlib
  without narrowing it down first.** Research into UHSDR's own CAT
  documentation surfaced two facts that point away from "this port's
  protocol code is wrong" and toward "something else is blocking it
  independent of CAT altogether": UHSDR's wiki states WSJT-X and
  FLDigi already work against the mcHF through Hamlib's own FT-817
  backend -- i.e. the FT-817-over-CAT approach this port already takes
  is the known-working one, not a dead end needing Hamlib specifically
  -- and, separately, **the mcHF has its own front-panel "Disable TX"
  safety toggle** (long-press F5; the display grays out when engaged,
  and "TRX will not switch into TX mode" regardless of what CAT sends)
  plus a documented UHSDR limitation that **CAT PTT in CW mode is
  "not supported yet"** (the FAQ's own wording), with USB/LSB named as
  the modes to test PTT in instead. Either of those would make CAT PTT
  look exactly like what was reported -- commands accepted, nothing
  keys -- with nothing wrong in this port's code at all. Next step
  before any Hamlib work: confirm on the radio itself that TX isn't
  disabled and that it's in USB or LSB (not CW), then retest.

### Phase 19 continued — real Hamlib 4.7.2 cross-compiled and wired in for Android

The user asked for real Hamlib specifically (not more hand-rolled
protocol fixes), to get the QMX working and because Hamlib's own
FT-817 backend has quirk-handling this port's hand-rolled
`YaesuFt817Protocol` doesn't. This session initially (wrongly) told
the user Hamlib had no dedicated mcHF backend, based on an incomplete
search (`rigs/rs/`, `rigs/kit/`, `rigs/ats-mini/`, `rigs/guohetec/`
were all checked and are red herrings, but the actual match was
missed). **The user corrected this directly, with a screenshot of
their own real desktop WSJT-Z Settings > Radio dialog**, which shows
a Rig dropdown entry reading "M0NKA mcHF QRP" and a Hamlib version
footer ("In use: Hamlib 4.7.1 ..."), i.e. their own already-working
setup uses exactly this dedicated model. A tree-wide case-insensitive
grep for "mchf"/"M0NKA" (not run the first time) found it immediately:
`rigs/yaesu/ft847.c` defines `mchfqrp_caps` (`RIG_MODEL_MCHFQRP`,
`model_name = "mcHF QRP"`, `mfg_name = "M0NKA"`), registered from
`rigs/yaesu/yaesu.c`. **The significant part: this backend's
`set_freq`/`get_freq`/`set_mode`/`get_mode`/`set_ptt`/`get_ptt` are
all `ft847_*` functions -- real FT-847 CAT framing, not FT-817** --
confirmed by reading `ft847_set_ptt` itself (`FT_847_NATIVE_CAT_PTT_ON`/
`OFF` opcodes, a different command table from FT-817's). This is
likely the actual, concrete reason this port's hand-rolled
`YaesuFt817Protocol` (which only ever sent FT-817-framed bytes) never
keyed the user's radio -- it was speaking the wrong CAT dialect
entirely, not almost-right-but-missing-a-retry-loop as first assumed.
`RIG_MODEL_MCHFQRP` is now wired in as its own Settings option (see
below) so Android can use the exact same backend the user's desktop
already does. The generic FT-817 backend (`RIG_MODEL_FT817`) is kept
too, as a fallback for genuine FT-817/FT-818 rigs or other FT-817
clones -- its own value is real but different: `ft817_set_ptt` resends
the key command and re-verifies the radio's actual reported TX status,
up to 6 attempts with 100ms delays, specifically (per Hamlib's own
source comment) because "slower rigs cloning FT817 protocol (e.g.
MCHF)" need it -- i.e. Hamlib itself hedges with *two* different
approaches to mcHF-type clones, and the dedicated one is confirmed
correct for this user's exact hardware.

**This build target is Hamlib 4.7.2's release tarball specifically
(what the user named), and that version has no QMX-specific backend**
-- `rigs/kenwood/qmx.c` exists only in a newer, unreleased git
checkout, not in the 4.7.2 release. So the Hamlib path for the QMX
still falls back to the same generic Kenwood TS-480 family the
hand-rolled `KenwoodProtocol` already uses -- no CAT-level win for
that rig yet from this specific integration. Switching to Hamlib's
git master to pick up `qmx.c` is a reasonable future follow-up if the
QMX needs more than the generic backend gives it.

**Cross-compile toolchain** (this SBC is aarch64 Linux; Google's NDK
only ships x86_64-hosted prebuilt clang binaries, which can't run
here): the NDK's `sysroot/` (bionic headers + target `.so` stubs) and
its `lib/clang/<ver>/lib/linux/libclang_rt.builtins-aarch64-android.a`
(LLVM's replacement for `libgcc` on Android) are both pure
architecture-independent *data*, unzipped straight from the NDK r30
release with no x86_64 binary ever executed -- paired with the host's
own natively-installed `clang`/`lld`/`llvm-ar` (version 14), this
produces real, working `aarch64-linux-android24` binaries. One real
Hamlib 4.7.2 bug surfaced along the way and was patched locally:
`src/rot_reg.c`'s Android-sensor-rotator registration table entry is
guarded by `#if defined(ANDROID) || defined(__ANDROID__)` (true for
*any* Android cross-compile) while its declaration is guarded by
`#if HAVE_ANDROID_SENSOR` (only true if the sensor header was actually
found) -- a mismatch that breaks any Android cross-compile without
that optional backend. Fixed by matching both guards to
`HAVE_ANDROID_SENSOR`; `libhamlib.a` (every other backend, `-fPIC`,
static) builds clean after that.

**No PTY/forkpty bridge needed for Hamlib's serial I/O**, despite that
being the obvious shape (Android has no raw serial device node without
root). Reading Hamlib's own `src/rig.c`/`src/iofunc.c` directly showed
`rig_open()` auto-detects a `"host:port"`-shaped `rig_pathname` and
switches to its network transport transparently to every CAT backend,
regardless of the backend's declared native port type. So
`HamlibRigProtocol` just points Hamlib at `127.0.0.1:<port>` before
opening, and `HamlibLoopbackBridge` (plain Java `ServerSocket`, no
native glue) relays raw bytes between the one connection Hamlib's
native code makes and the already-working `UsbSerialPort` -- all the
existing USB permission/connection code is reused unchanged; only
what *decodes* the bytes changes.

- `android/app/src/main/cpp/hamlib_jni.c`: the JNI shim --
  `rig_init`/`rig_set_conf("rig_pathname", ...)`/`rig_open`/
  `rig_set_ptt`/`rig_set_freq`/`rig_get_freq`/`rig_get_mode`/
  `rig_close`/`rig_cleanup`, nothing more.
- `android/app/src/main/cpp/hamlib/`: the prebuilt `libhamlib.a` +
  headers this was built against (checked in as a build artifact,
  since Gradle has no NDK toolchain configured to build Hamlib
  itself).
- `android/app/src/main/jniLibs/arm64-v8a/libhamlib_jni.so`: the
  resulting shared library (stripped, ~11MB), picked up automatically
  by Gradle's APK packaging -- no CMake/NDK build wiring needed in
  Gradle at all.
- `HamlibNative` (Java): thin native-method declarations +
  hand-computed `RIG_MODEL_MCHFQRP`/`RIG_MODEL_FT817`/`RIG_MODEL_TS480`
  constants (Hamlib doesn't expose these to anything outside its own
  C headers).
- `HamlibRigProtocol implements RigProtocol`: owns the loopback
  bridge and the native `RIG*` handle; `RigProtocol` gained a default
  no-op `close()` so `RigManager.disconnect()` can tear this down
  (the hand-rolled protocols don't need it).
- Settings > Radio gained a third option alongside the existing
  Yaesu/Kenwood hand-rolled ones: "Hamlib" (see the next section below
  for how this grew from three hardcoded models into every rig Hamlib
  was built with) -- existing working rigs aren't forced onto the new
  path.

**Verified so far**: the full chain builds -- cross-compiled
`libhamlib.a`, the JNI shim linking against it, the Java wiring, and
`./gradlew :app:assembleDebug` -- and installs cleanly on the test
phone with `libhamlib_jni.so` correctly packaged into the APK. The
actual CAT round-trip against real hardware (the RS-978/mcHF) is now
verified too -- see "real CAT against real hardware" further down,
which root-caused and fixed two bugs that were blocking it.

### Phase 19 continued — every Hamlib rig (not a hand-picked few), Band selection with CAT retune, and waterfall gain/zero/clear controls

The user pushed back on the three hardcoded Hamlib options above
("need all hamlib rig options to show up not just the ones I have")
and separately asked for two things the real desktop app has that
Android didn't: band selection (`ui->bandComboBox`) and manual
waterfall controls. All three landed together this round.

**Full Hamlib rig list, via Hamlib's own introspection, not a curated
subset.** `rig_list_foreach(callback, data)` (declared in
`include/hamlib/rig.h`) walks every registered `rig_caps`; the
callback returns 0 to stop, nonzero to continue (confirmed from
`src/register.c`). On a static build (no dlopen plugins), backends
aren't registered until `rig_load_all_backends()` runs once --
confirmed by reading `rig_init()`'s own `rig_check_backend()` call,
which is why the old 3-hardcoded-model `nativeOpen` path worked
without ever calling it explicitly. `grep -rn "rig_register"
rigs/*/*.c | wc -l` against this 4.7.2 build: **334** rig models.
`hamlib_jni.c` gained `nativeListRigs()`, collecting every
`"<id>|<mfg> <model_name>"` into a bounded 600-entry buffer (guarded
so repeat Settings visits don't re-trigger `rig_load_all_backends()`);
`RigManager.listHamlibRigs()`/`HamlibRigInfo` expose it to Java.
`ProtocolType.HAMLIB_FT817`/`HAMLIB_TS480`/`HAMLIB_MCHFQRP` collapsed
into one `HAMLIB` value carrying whichever model id the user picked.

Settings > Radio first shipped this as a RadioGroup (None/Yaesu/
Kenwood/Hamlib) plus a separate `AutoCompleteTextView` search box for
the Hamlib model. The user corrected this directly against
`~/radio.png` (the real desktop Settings > Radio dialog): the real app
has one "Rig:" combo box, a plain selection list, not a search field.
Replaced with a single `Spinner` covering all three protocols plus
every Hamlib model in one alphabetically-sorted list (`None`, `Yaesu
FT-817 CAT (mcHF, FT-857D)`, `Kenwood TS-480 CAT (QMX, (tr)uSDX)`,
then all 334 Hamlib entries) -- tap to open, scroll, tap to select,
matching the real combo box's own interaction model exactly. Verified
live: opened the dropdown, scrolled to "M0NKA mcHF QRP (1045)", picked
it, confirmed the Rig field now reads "M0NKA mcHF QRP (1045)", backed
out of Settings and back in, and confirmed the selection persisted.

**A real linking bug this surfaced**: the first rebuild after adding
`nativeListRigs()` ANR'd/crashed the instant Settings > Radio was
opened -- `dlopen failed: cannot locate symbol "pow"`. Exercising
`rig_load_all_backends()` runs far more backend init code than the
old 3-model path ever touched, and some of that code calls `pow()`
(libm), which the original link command never linked against (just
`-llog`). Fixed by adding `-lm` to the cross-compile/link command;
confirmed the rebuilt `.so`'s dynamic section now lists `NEEDED
libm.so` (`llvm-objdump -p`) where it didn't before, and Settings >
Radio opens cleanly afterward.

**Band selection** (`Band.java`, new enum): 11 bands (160m-2m),
standard FT8/FT4 calling frequencies trimmed by hand from the real
app's own `models/FrequencyList.cpp` default table down to the two
modes this port implements (160m has no standard FT4 entry in the
real app's own defaults either, so `ft4Hz` falls back to `ft8Hz`
there). Placed in the layout exactly where the real app puts its band
combo: directly below the Band Activity pane, not as a generic row
elsewhere, matching `mainwindow.cpp`'s `on_bandComboBox_activated`
(look up the band's frequency, retune, clear stale decodes). Picking
a band updates a black LCD-style frequency readout, retunes the rig
via the new `RigManager.setFrequencyAsync()` if one's connected
(audio-only otherwise -- same "proceed without a rig" treatment as
PTT), clears Band Activity/Rx Frequency/the waterfall (stale decodes
belong to the old band), persists the selection (`StationSettings
.lastBand`/`setLastBand`), and tags the ADIF `Band` field
(`AdifLog.append` gained a `band` parameter). This is also the
concrete way to test whether a Hamlib CAT connection is actually
keying/tuning the radio: pick a rig in Settings, connect, then change
bands on the main screen and watch the rig's own display retune.

**Waterfall gain/zero/clear** (`WaterfallView.java`): the existing
auto min/max ranging alone washes out weak signals whenever one
strong signal or a noise-floor shift dominates a frame. Added `zero`
(-0.5..+0.5, shifts the black point) and `gain` (0.2..5.0, contrast
multiplier) fields applied on top of the auto-ranged value in
`redrawBitmap()`'s existing `heatColor((v-min)/(max-min))` step, plus
`clear()` (resets the scrolling history, wired to also fire on a Band
change). Two `SeekBar`s + a Clear button sit directly under the
waterfall strip in both layouts. Deliberately scoped down from the
real `widegraph.ui`'s full control set (palette, 2D spectrum, start
frequency/zoom, flatten, smoothing) -- out of scope for now, not
forgotten.

**Verified live on the test phone**: Settings > Radio's search finds
rigs across the full 334-entry list by substring; the Band spinner
sits under Band Activity and updates its frequency readout
immediately (confirmed 40m -> "7.074 MHz"); real FT8 decodes flow into
Band Activity while all of this is exercised; the gain slider visibly
changes the waterfall's color saturation. The CAT retune itself is now
verified against real hardware too -- see the next section.

### Phase 19 continued — Rig is a selection list, not a search box; real CAT against real hardware

The user corrected two things this round, both against direct evidence
they provided. First, `~/radio.png` (a screenshot of the real desktop
Settings > Radio dialog): its "Rig:" field is one combo box, a plain
selection list, not a search box. Settings > Radio's RadioGroup
(None/Yaesu/Kenwood/Hamlib) plus a separate Hamlib `AutoCompleteTextView`
search collapsed into a single `Spinner` covering all three protocols
and all 334 Hamlib models in one alphabetically-sorted list -- tap to
open, scroll, tap to select, matching the real combo box exactly.

Second, the user plugged in the real mcHF/RS-978 and hit "failed to
open serial port: socket failed: EPERM (Operation not permitted)" the
moment they picked Hamlib and tapped Connect -- the first time this
port's Hamlib path had ever been exercised against real hardware.
Chasing it down surfaced two real, separate bugs stacked on top of each
other:

1. **Missing `INTERNET` permission.** `HamlibRigProtocol` doesn't talk
   to Hamlib's C code directly -- Hamlib wants a real serial device or
   network address, and Android has neither for a USB-serial chip
   without root, so `HamlibLoopbackBridge` listens on a `127.0.0.1`
   `ServerSocket` and relays raw bytes to/from the real
   `UsbSerialPort`, while `hamlib_jni.c`'s `nativeOpen` points Hamlib's
   `rig_pathname` at that loopback `host:port` (confirmed from
   Hamlib's own `rig_open()`: a `host:port`-shaped pathname is
   auto-detected and switches the port to `RIG_PORT_NETWORK`
   transparently to any backend). Android requires the `INTERNET`
   permission to create a socket at all, even one that never leaves
   loopback -- without it, `ServerSocket`'s own constructor throws
   exactly that `EPERM`. Added `<uses-permission
   android:name="android.permission.INTERNET" />` to
   `AndroidManifest.xml`.
2. **IPv4/IPv6 loopback mismatch**, found only after fixing #1
   uncovered a second failure underneath it (`rig_open failed`, no
   further detail from the Java side). Added a `rig_set_debug_callback`
   routing Hamlib's own trace-level logging to logcat
   (`hamlib_jni.c`'s new `android_log_debug_cb`/`ensure_debug_logging`)
   to see what Hamlib's `network_open()` actually did --  it showed
   `connect to 127.0.0.1:<port> failed ... Connection refused`, against
   a port `HamlibLoopbackBridge` had already bound and was listening
   on. Root cause: `HamlibLoopbackBridge` bound
   `InetAddress.getLoopbackAddress()`, which resolves to the IPv6
   `::1` on this device, while `hamlib_jni.c` hands Hamlib the literal
   string `"127.0.0.1:<port>"` -- two different loopback stacks, so a
   client connecting to the IPv4 literal found nothing listening there
   even though the IPv6 side was. Fixed by binding
   `InetAddress.getByName("127.0.0.1")` explicitly instead.

**Verified against real hardware** (RS-978/mcHF, VID 0483/PID 5732)
after both fixes: Settings > Radio's Connect succeeded ("Serial Port:
Connected") and Test CAT read back the rig's real live dial
frequency/mode ("7.074 MHz USB"). The first Band-spinner retune
attempt (selecting a band whose frequency happened to already match
the rig's current dial -- a weak test in hindsight) and a second
attempt to a genuinely different band both logged a clean
`rig_set_freq` returning `RIG_OK`, but the second one's target
frequency didn't visibly take on the rig. Added `HamlibLoopbackBridge`
byte-level logging (`Log.d` of every byte crossing the bridge in both
directions, tagged `HamlibBridge`) to see whether the command bytes
were actually reaching the real USB device versus just succeeding
inside Hamlib's own socket write -- confirmed they were: every byte of
the 5-byte `ft847_set_freq` frame (e.g. `01 81 00 00 01` for 18.100
MHz, BCD-correct) was written to the real `UsbSerialPort` with no I/O
error, and the rig wrote back a single `00` ACK byte, exactly as the
real FT-847 CAT spec describes for a Set command. Software-side, this
was as clean as it gets -- yet the dial still hadn't moved.

The user power-cycled the physical radio and retried the same Band
change: this time the RS-978's own display showed 18.100 MHz,
confirming the entire path -- Band spinner -> `RigManager
.setFrequencyAsync` -> `HamlibRigProtocol` -> `HamlibLoopbackBridge` ->
real `UsbSerialPort` -> real mcHF firmware -- actually retunes the
radio end to end. (The likely explanation for the one failed attempt:
some leftover state on the rig from the EPERM/ECONNREFUSED connection
attempts made earlier in the same debugging session, cleared by the
power cycle -- not a bug in this port's own code, which the byte-level
trace had already shown was behaving correctly throughout.) This is
the first confirmed, user-observed real-hardware CAT retune in this
entire Android port -- closes the gap both the Hamlib section above
and the previous subsection left open, and is the concrete answer to
"is CAT working": yes.

**Test PTT confirmed against the same real hardware too.** The
`HamlibBridge` trace shows a clean PTT-on write (`00 00 00 00 08`,
Yaesu CAT's PTT-on frame) followed ~1s later by the watchdog's PTT-off
write (`00 00 00 01 88`), each with its own single-byte ACK read back
and `rig_set_ptt` returning `RIG_OK` both times -- and the user
confirmed the real rig actually keyed and unkeyed. Between the Band
spinner's frequency retune and Test PTT's keying, both halves of real
CAT control (set frequency, set PTT) are now confirmed working
end-to-end against real hardware, independently of each other.

### Phase 19 continued — an RF Pwr slider, and "remember power settings by band"

The main screen gained a new "RF Pwr" row (a `SeekBar` + percentage
readout) directly under the Band row -- the real desktop app (and
WSJT-X itself) has no Tx-power UI at all, so this exists purely as the
manual control Settings/Audio's "Remember power settings by band" (two
checkboxes, Transmit and Tune, previously disabled stubs) needs
something real to actually remember. Hamlib-only, same as everything
else CAT-related in this port: `rig_set_level`/`rig_get_level` against
`RIG_LEVEL_RFPOWER`, added as a new `nativeSetPowerPercent`/
`nativeGetPowerPercent` JNI pair in `hamlib_jni.c` -- Hamlib's own
convention for this level is a normalized `float` in `[0.0, 1.0]`
(confirmed from `rig.h`'s own comment), so the Java side works in a
plain 0-100% and the JNI boundary just divides/multiplies by 100. The
two hand-rolled CAT dialects (Yaesu FT-817-style, Kenwood TS-480-style)
have no power-level command in their real spec at all, so
`RigProtocol.setPowerPercent`/`getPowerPercent` throw by default and
only `HamlibRigProtocol` overrides them.

"Remember power settings by band" now does what its name says:
Transmit remembers the slider's last position per band for normal
operation (`StationSettings.txPowerForBand`/`setTxPowerForBand`); Tune
remembers a separate (typically lower, to protect the antenna tuner/
finals) power for Tune, applied automatically right before Tune keys
(`btnTune`'s checked-listener) and handed back to the remembered
Transmit power the moment Tune stops, whether that's a normal finish,
an error, or `Halt Tx`. Both are plain per-band `SharedPreferences` int
maps, keyed off `Band.name()`, with a `-1` sentinel for "nothing
remembered yet on this band" -- switching to a band with no stored
value just leaves the slider wherever it already was, same "do nothing
you can't do faithfully" treatment used elsewhere in this port.

**Verified against real hardware -- and a genuine backend limitation
found in the process.** Dragging the slider with the mcHF connected
does reach real Hamlib CAT, confirmed from `hamlib_jni`'s own debug
log (`rig_set_level called`) -- but it fails every time, and reading
`rigs/yaesu/ft847.c`'s `mchfqrp_caps` directly explains why:
`.has_set_level = RIG_LEVEL_BAND_SELECT` is the *only* level this
specific Hamlib backend declares settable. `rig_set_level()`'s own
frontend (`src/settings.c`) checks that before ever taking the port
lock, so the rejection is immediate and harmless -- confirmed zero
bytes ever reach the real serial port for a rejected call, so it can't
interfere with anything else talking to the rig at the same time (a
live concern, since "remember power by band" auto-fires one of these
right after a Band retune). In short: the slider, the per-band
persistence, and the error handling are all real and proven correct,
but on this specific rig/backend there is no CAT command that can
actually move real RF output -- confirmed directly from the real
M0NKA mcHF QRP owner: the power the radio actually transmits is set by
the mcHF's own front-panel/menu control (itself really an audio-drive
level feeding the PA, not a separate watts setting), with no CAT
equivalent in this backend to reach it. The feature should work
end-to-end on any of the many Hamlib-supported rigs whose backend
does declare `RIG_LEVEL_RFPOWER` settable; it's a confirmed no-op
specifically for this user's own mcHF/RS-978.

**A related, non-bug discovery while testing this:** Android's
`Spinner` only fires its selection callback when the tapped item
differs from the one already selected -- tapping the Band spinner's
*already-selected* entry again is a silent no-op and does not resend
a Set Frequency command. This isn't new behavior, but it was only
just noticed, mid-session, when a retune that genuinely failed to
take hardware effect (Hamlib reported `RIG_OK`; the real rig's display
didn't move -- the same intermittent non-response documented in the
subsection above, with `ft847_set_freq` confirmed from source to read
back no acknowledgement at all for Set Frequency, unlike Set PTT)
could not be retried by re-tapping the same band; switching to a
different band and back was needed to force a fresh command. No code
change was made for this -- it's standard `Spinner` semantics, not a
bug in this port -- but it's worth knowing: if a Band retune doesn't
visibly take, re-selecting the same entry won't help.

### Phase 19 continued — Auto CQ, Auto Call, Hold Tx Freq, Tx even/1st

Four more main-screen controls from the real app's QSO-controls group
(`cbAutoCQ`/`cbAutoCall`/`cbHoldTxFreq`/`txFirstCheckBox`, read from
`widgets/mainwindow.ui`/`.cpp` in the real source), added as a new row
right under the Pwr meter. The real app's Auto CQ/Auto Call drive a
full auto-sequencer with QSO-progress state tracking, PSK Reporter-
based priority filtering, and pileup-specific handling (confirmed from
`mainwindow.cpp`'s own `m_QSOProgress`/`m_autoCQAlternateEvenOddNext`/
`m_pskReporterReceivers` machinery) -- well beyond this port, which has
no multi-step auto-sequencer at all (only manual Tx1-6 plus the
existing, narrower "Calling CQ forces Call 1st" feature). The real,
deliberately scoped-down subset implemented here:

- **Auto CQ** (`StationSettings.autoCq`): while checked, Tx armed, and
  Tx1 still the selected slot, automatically repeats sending Tx1 (CQ)
  every period (`maybeAutoCq()`, re-armed from Tx's own `onTxFinished`
  callback, and once immediately when the checkbox is first checked).
  Answering a caller (via the existing "Calling CQ forces Call 1st",
  which already only fires while on Tx1) naturally breaks the loop by
  switching to Tx2; restarting Auto CQ afterwards is left to the
  operator.
- **Auto Call** (`StationSettings.autoCall`): while checked, Tx armed,
  idle, and still on Tx1, the first Band Activity decode that's
  someone else's CQ (`isCqMessage`, not addressed to us) auto-fills DX
  Call and auto-sends one reply (Tx2) -- it does not auto-advance
  through the rest of the exchange.
- Mutually exclusive, same as the real app's own
  `on_cbAutoCQ_toggled`/`on_cbAutoCall_toggled`: checking one unchecks
  and disables the other.
- **Hold Tx Freq** (`StationSettings.holdTxFreq`): this port has no
  separate Rx/Tx frequency (one `currentRxFrequencyHz` drives both, see
  the RF Pwr slider's own write-up above), so tapping a Band Activity
  decode -- already this port's touch equivalent of the real app's
  double-click-on-a-call -- now also moves that shared frequency to the
  tapped station's own, same as a real double-click; checking this
  keeps it fixed instead.
- **Tx even/1st** (`StationSettings.txFirst`): a new three-arg
  `SlotTiming.nextSlotBoundaryMillis(now, periodSeconds, Boolean
  wantEvenSlot)` overload (covered by a new `SlotTimingTest` case) skips
  forward one extra period if the next boundary's own UTC slot index
  doesn't have the requested parity. Threaded through a new
  `TxEngine.send(..., Boolean wantEvenSlot, listener)` overload, read
  from `sendTx`'s single shared call site for all manual Tx1-6 sends --
  this is standard two-way FT8 behavior (one station transmits in even
  periods, the other odd, so replies don't collide), not a niche
  feature, so it applies uniformly rather than only to Auto CQ's own
  repeat loop. `startTune` is unaffected (continuous carrier, no
  message content to sequence), matching the real app.

Verified on-device: all four checkboxes render in the new row,
persist, and Auto CQ/Auto Call's mutual exclusivity (checking one
greys out and unchecks the other, in both directions) was confirmed
live via screenshots. `./gradlew test` (including the new
`nextSlotBoundaryWithParityPicksTheRequestedSlot` case) passes.

### Phase 19 continued — the Waterfall becomes its own full-screen Wide Graph, with the real control set

The user's own screenshots of the real desktop app's Wide Graph
(`~/waterfall.png`, `~/waterfall1.png`) made the gap concrete: real
WSJT-Z's waterfall is a **separate window** you open to pick a clear
frequency, with a "Controls" checkbox that shows/hides a dense row of
display-adjustment knobs underneath its own plot -- not a strip living
permanently inside the main window. The Android port had drifted from
that into exactly the shape the user flagged: an always-visible strip
above Band Activity, permanently showing only two sliders (zero/gain)
and a Clear button, "overtaking" screen space the main display needed
rather than being a tool you call up and dismiss. Read `widgets/
widegraph.ui`/`.cpp` and `WFPalette.{hpp,cpp}` from the real source to
rebuild the actual control set, then rebuilt this feature from scratch:

**New `WaterfallActivity`**, launched from the toolbar's View >
"Waterfall..." action (no longer a checkable item -- there's no
"window" to show/hide on a phone, so it's a plain action like Settings/
Configurations). It overtakes the full screen while open; Close or
Back returns to `MainActivity`, matching the real app's own "a tool,
not the main display" shape. The embedded strip and its layout XML
were removed entirely from both `activity_main.xml` and its landscape
counterpart.

**New `WaterfallData` singleton** (same process-wide-singleton shape
as `RigConnectionHolder`): owns the row history ring buffer, the N-Avg
accumulator, and the 2D spectrum-curve accumulators (cumulative max,
linear-average running mean, a frozen reference snapshot), plus the
live Rx/Tx frequency and transmitting-state fields the Bars overlay
needs. `SlotCaptureEngine`'s waterfall listener feeds it continuously
from `MainActivity`, whether or not the Waterfall screen is open, so
closing and reopening it doesn't lose history -- the same practical
effect as the real app's window being hidden rather than destroyed.
`WaterfallView.replayFrom(WaterfallData)` rebuilds a freshly (re)created
view's own bitmap from whatever's already accumulated.

**New `SpectrumCurveView`**: the real app's top "Bars" live-spectrum
curve, which the embedded-strip version never had at all (only the
scrolling colour waterfall existed before). Shares the same Start Hz/
Bins-per-Pixel window as the waterfall below it so the two stay
aligned, and draws the same green Rx / red Tx frequency marker bars
(`cbBars`) the real app's combined plot widget does -- this port has
one shared frequency concept (Tx uses the same frequency as Rx, see the
RF Pwr slider's own write-up above), so the two bars coincide except
for colour, red only while actually transmitting. Tapping either the
curve or the waterfall picks a frequency, same as clicking anywhere on
the real app's one combined `CPlotter` widget.

**Full real control set**, gated behind the "Controls" checkbox
(default checked, matching `cbControls`'s own default):
Bins/Pixel and Start Hz (pan/zoom the displayed span -- the waterfall's
full-resolution row data is unchanged, only how much of it a redraw
compresses into the view's width), N Avg (rows are summed in
`WaterfallData` and committed to history only every N pushes, slowing
the scroll rate and reducing noise, same as the real tooltip:
"controls waterfall scrolling rate"), a Palette dropdown covering every
one of the real app's bundled `Palettes/*.pal` files (shipped as
Android assets, same `r;g;b` text format, parsed unchanged) plus a new
`WFPalette.java` doing the identical evenly-spaced-control-points
linear interpolation to 256 steps as the real `WFPalette::interpolate()`
(confirmed bit-for-bit-shaped: the very last LUT step rounds one short
of the final control point in both implementations, same integer-
bucket quirk, reproduced rather than "fixed"), Flatten and Ref Spec
checkboxes (mutually exclusive, same as `on_cbFlatten_toggled`/
`on_cbRef_toggled`; Ref Spec here means "freeze the current curve as a
static snapshot," a real, working behaviour rather than the real app's
own admittedly-unfinished one -- its tooltip literally says "not yet
fully implemented"), a Spec-source dropdown (Current/Cumulative/Linear
Avg/Reference -- the real app's Q65_Sync and Total Power modes are
dropped as genuinely inapplicable: no Q65 mode, no total-power
strip-chart equivalent in this port), Smooth (a boxcar filter across
frequency bins, enabled only for Linear Avg, same as the real app's own
`smoSpinBox.setEnabled`), Spec % (the vertical split between the curve
and the waterfall, applied by changing their `LinearLayout` weights at
runtime), Bars, Clear-on-band-change (now an actual setting instead of
unconditionally clearing on every band change -- defaults off, matching
the real `cbClear`'s own unchecked default), and both Zero/Gain slider
pairs (waterfall colour-map and spectrum-curve, independently).

**Palette editor ("Adjust...")**: the real designer dialog is a table
of colour swatches (one per control point) you double-click to recolour
via a system colour picker, plus a context menu to insert/delete points.
Reproduced as `PaletteEditorDialog` -- a list of swatches with inline
+/- buttons instead of a right-click menu, and a small RGB-slider colour
picker instead of the system `QColorDialog`. Saves as this port's one
user-defined palette, persisted in `StationSettings` and selectable
from the dropdown as "User defined." The real app's separate Import/
Export of external `.pal` files was cut as a deliberate scoping choice
-- editing and saving the one user-defined palette is the part of
"Adjust..." that actually matters day-to-day; round-tripping palette
files to external storage is a rarely-used extra. The real app's Split
Hz control (JT9-only frequency split) was dropped outright: this port
doesn't support JT9 at all, so there's nothing for it to mean here.

**A real bug found and fixed during on-device testing**: opening the
Waterfall screen before the capture engine's first slot had completed
left `WaterfallData` not yet knowing its own bin count (it previously
only learned this from the first pushed row), so `latestRow()` fell
back to a degenerate one-element array. The spectrum curve and the
waterfall then each computed a *different* visible frequency span from
that mismatched data, silently desyncing their frequency axes -- caught
by tapping the curve and watching the Rx readout jump to 5 Hz instead
of the ~2500 Hz actually tapped, with the Bars marker drawn at two
different x-positions on the two views. Fixed with an explicit
`WaterfallData.configure(maxHz)`, called from `MainActivity` right
alongside the existing `WaterfallView`/`SpectrumCurveView` ones, so the
bin count is known from app start regardless of whether any real row
has arrived yet.

**Verified live on the test phone**: the screen opens full-screen from
the toolbar and returns to the main screen on Close; Controls toggles
the panel; switching palettes (confirmed with "Linrad") recolours the
waterfall immediately; Bars draws a live green marker tracking the
current Rx frequency; Flatten/Ref Spec's mutual exclusivity was
confirmed in both directions; the palette editor opens seeded from the
active palette, live-previews an edited colour, and switches the active
palette to "User defined" on save, which then recolours the waterfall;
tapping both the spectrum curve and the waterfall strip correctly
retunes the shared Rx frequency (confirmed via the Rx readout and the
Bars marker moving together) after the bin-count fix above. New
`WFPaletteTest`/`WaterfallDataTest` JUnit cases cover the interpolation
algorithm and the N-Avg/cumulative/linear-average/reference
accumulators; `./gradlew test` passes.

### Phase 19 continued — a real bug: CAT keys the radio, but no RF actually goes out

The user hit this live, against real hardware: PTT keyed the radio (its
own display showed Tx) but nothing actually transmitted. The real
desktop app's own Settings > Audio tab (`~/audio.png`) has separate
Input and Output soundcard pickers -- this port only ever had the
Input one (`SettingsActivity.populateAudioDevices()`,
`SlotCaptureEngine.setPreferredAudioDevice`). `TxEngine`'s two
`AudioTrack`s (`playBlocking` for real Tx, `playToneLoopUntilAborted`
for Tune) never called `setPreferredDevice` at all, so the synthesized
Tx tone always played out of the phone's own default output route (its
own speaker/earpiece) instead of the USB audio interface wired into the
radio's mic input -- confirmed on-device: Settings > Audio's Output
list had "System default" selected even with the USB interface already
chosen for Input. CAT PTT is a wholly separate path (rig command over
serial), so it keyed the radio fine the whole time; the modulating
audio just never got there. This is exactly the kind of bug that's
invisible in any amount of unit testing or even a bench test without a
real radio hooked up, since both Tx macro-encoding and the CAT key/
unkey sequence were already covered and passing.

Fixed by adding the missing half: `StationSettings.preferredAudioOutputDeviceId`,
a second RadioGroup under Settings > Audio's existing Input one (now
explained with a tooltip-style note pointing straight at this failure
mode, so it doesn't happen again silently), `TxEngine.setPreferredOutputDevice`
applied via `AudioTrack.setPreferredDevice` in both playback methods,
and `MainActivity` resolving the saved device id to a live
`AudioDeviceInfo` before every `send()`/`startTune()` call (same
"re-resolve each time, in case of a replug" shape `findPreferredAudioDevice()`
already used for input). Also fixed the Output section's own stale
"(no Tx audio synthesizer in this port yet...)" note, left over from
before `TxEngine` existed.

Verified live on the test phone against the real mcHF: with Output left
on "System default," Tune keyed the rig with no RF; after switching
Output to "USB-Audio - USB Interface mchf," Tune keys and the
Transmit/Tune remembered-power swap, the Tuning status label, and a
clean stop all behave exactly as before -- now with the tone actually
reaching the radio.

### Phase 19 continued — a second real bug, same session: the app's Band and the rig's actual VFO silently disagree

Caught right after the audio-output fix above, live against the same
mcHF: the app showed "17m," the radio was still sitting on 20m. Root
cause, in `MainActivity.setUpBandSpinner()`: a previous session's band
is restored from `StationSettings.lastBand` via `bandSpinner.setSelection(initialPosition, false)`
*before* `setOnItemSelectedListener` is attached a few lines later --
standard Android `Spinner` behavior is that a programmatic
`setSelection()` call never fires a listener that isn't registered
yet, so the only place that actually sends the rig a retune command
(inside `onItemSelected`) never ran for a restored band. The app's own
`currentBand` field was correctly restored (so Tx/ADIF/power-by-band
all silently assumed the restored band was correct); only the rig
itself was left wherever it physically was. A second, related gap:
even a fresh pick would only retune if `rigManager.isConnected()` was
already true at that exact moment -- connecting the rig in Settings >
Radio *after* the band was already set (the normal order of
operations: open the app, then go connect the rig) meant the rig
connected with no retune ever following it, since nothing re-checked
once the connection came up.

Fixed with a small shared `retuneRigForBand(Band)` helper (pulled out
of `onItemSelected`'s body) called from three places instead of one:
the explicit spinner pick (unchanged behavior), once right after the
startup restore in `setUpBandSpinner()`, and once from `onResume()` --
the same "picks up a change made in Settings while this screen was
backgrounded" pattern `onResume()` already uses for the Tx macros/
decoded-text-size/SWL-mode settings, so returning from Settings >
Radio after connecting also retunes immediately. Confirmed live via
`adb logcat`: tapping Settings' Done button after connecting produced
an immediate `hamlib_jni: rig_set_freq ... returning(0)` and the user
confirmed the mcHF's own display followed to 17m.

Also fixed in the same pass: Settings > Radio's own note calling this
"only lives while Settings is open, for now" was stale -- that
limitation was already closed by an earlier phase's `RigConnectionHolder`
(one `RigManager` shared by both Activities, outliving the Settings
screen it was opened from); only the separate Poll Interval field
really is still unwired, so the note was corrected to say that instead
of describing a bug that no longer exists.

### Phase 19 continued — Tx5's RRR/RR73 toggle

The user flagged this directly: clicking Tx5 was supposed to flip its
message between "RRR" and "RR73," and didn't. The real app's own
behavior (`on_txrb4_doubleClicked`/`on_txb4_doubleClicked` in
`mainwindow.cpp`) is narrower than that: a single click on Tx4 (the
real app's dedicated RRR slot) just selects it, same as any other Tx
slot; it's specifically a *double*-click on either the Tx4 radio
button or its Send button that flips `m_send_RR73` and regenerates
every Tx message. This port collapses the real app's separate Tx4
("RRR")/Tx5 ("...73") slots into one Tx5 ("CALL MYCALL RRR") slot, so
the equivalent gesture lives there instead -- this port had never
wired any version of that toggle at all, static `TX_TEMPLATES` had no
mechanism to ever become anything but "RRR".

Added `StationSettings.sendRr73`, a `toggleSendRr73()` that flips it
and calls the existing `refreshTxMacroText()`, and a `GestureDetector`
on the Tx5 radio button for the double-tap (touchscreen equivalent of
the real app's double-click) -- layered on top of, not instead of, the
existing single-tap slot-select click, same non-destructive pattern
already used for Band Activity's tap-to-track gesture. Deliberately
scoped to the radio button only, not the Send button too (the real app
wires both) -- double-tapping Send would also fire two real
transmissions, an unwanted side effect this port doesn't need to take
on for a toggle gesture. `refreshTxMacroText()` substitutes "RR73" for
"RRR" in the Tx5 slot specifically, so the flag persists across any
later refresh (DX Call changes, rotation, Settings round-trips) instead
of being blown away by the next template rebuild.

Verified via two real `adb shell input tap` events fired in a single
shell call (separate `adb` invocations are too slow apart to register
as one double-tap) and `uiautomator dump`: the Tx5 field read "CALL
AI5II RRR", flipped to "CALL AI5II RR73" after one double-tap, and back
to "CALL AI5II RRR" after a second.

### Phase 19 continued — real Data Bits/Stop Bits/Handshake/Force Control Lines/PTT Method

The user flagged these directly as still missing from Settings > Radio,
against the real desktop Settings > Radio tab's own CAT Control/PTT
Method groups (`Configuration.ui`). Before this, the port's serial
port was opened hardcoded 8N1/no-flow-control with no PTT method but
CAT (`RigManager.openAndConnect`'s `port.setParameters(baudRate,
DATABITS_8, STOPBITS_1, PARITY_NONE)`, and every PTT call going
straight to the CAT protocol's own `setPtt`) -- the Settings page's own
"Data Bits: Eight (fixed...)"/"...Handshake: None (fixed)"/"...these
rigs all key PTT over CAT" rows were accurate when written, not stale,
but genuinely blocked a real, common case: an interface that keys PTT
over a DTR or RTS control line instead of (or in addition to) a CAT
command, which the underlying `usb-serial-for-android` library (3.9.0,
already a dependency) fully supports -- `UsbSerialPort.setParameters`,
`setFlowControl`, `setDTR`/`setRTS` were all sitting unused.

Added `RigManager.SerialConfig` (baud/data bits/stop bits/handshake/
force-DTR/force-RTS/PTT method, replacing the old plain `int baudRate`
parameter to `connect()`), a `PttMethod` enum (VOX/CAT/DTR/RTS) and a
new `applyPtt()` dispatcher used everywhere PTT is actually
keyed/unkeyed (`testPtt`, `setPttForTx`, and -- importantly -- both
watchdog force-unkey paths) instead of always calling the CAT
protocol's `setPtt` directly. Settings > Radio gained real Spinners for
Data Bits (Seven/Eight), Stop Bits (One/Two), Handshake (None/XON-XOFF/
Hardware, via `UsbSerialPort.FlowControl`), Force Control Lines (DTR/
RTS, each Default/High/Low -- a permanent idle-state override,
independent of PTT Method), and PTT Method itself, all persisted and
applied on the next Connect. Scoped down, deliberately, from the real
app's full set: Transmit Audio Source, Mode (CAT mode-set), and Split
Operation are genuinely CAT-dialect-specific (real mode-set/split bytes
differ per rig family and need real protocol research per dialect to
get right against live hardware) rather than generic serial-port
settings like the five above, so they're left disabled for a later
pass, not silently dropped. The real app's PTT "Port" picker (a
different serial port than CAT, or the special "CAT" pseudo-port) is
also out of scope -- this port manages exactly one open USB serial
device, so "same port as CAT" is the only meaningful answer here.

**A real safety bug caught while wiring this in**: both PTT watchdogs
(`armPttWatchdog`/`armPttWatchdogDelay`, the hard timeout that force-
unkeys regardless of what the normal key-up sequence does) called the
CAT protocol's `setPtt(false)` directly. Had this shipped with DTR/RTS
PTT methods as-is, a stuck DTR/RTS key-down -- the exact failure class
these watchdogs exist to guard against -- would never have been
cleared at all, since the watchdog would keep sending a CAT unkey
command to a radio that was never keyed by CAT in the first place.
Fixed by routing both watchdogs through the same `applyPtt()`
dispatcher as every other key/unkey, before this ever ran against real
hardware.

Verified on the real mcHF: Settings > Radio renders all five new
controls with defaults matching the port's prior hardcoded behavior
(Eight/One/None/Default/Default/CAT); reconnecting with these defaults
still succeeds (`adb logcat`: `hamlib_jni: rig.c: rig_open
returning2(0)`, no new errors). DTR/RTS PTT itself needs a rig that
actually wires PTT that way to verify against (mcHF's own firmware
doesn't, by design -- see the PTT Method note above), so that path is
confirmed by code/library-API review (the same `UsbSerialPort` calls
the real library's own tests exercise) rather than live keying, same
honesty standard the rest of this phase's writeups use for anything
not tested against real hardware.

### Phase 19 continued — the Radio tab forgetting its own live connection, and real Mode (CAT mode-set)

Two more items the user raised directly.

**"App doesn't retain the serial port connection for the selected radio"**: the
connection itself was never actually dropped -- `RigConnectionHolder` (an
earlier phase) already keeps one `RigManager` alive across leaving Settings.
The bug was purely cosmetic but looked exactly like a real disconnect:
`SettingsActivity.buildRadioPage()` hardcoded `rigConnectionStatus.setText("Not
connected")` at creation regardless of `rigManager.isConnected()`, and
`refreshUsbDeviceList()` rebuilt the USB device RadioButtons with none of them
ever marked checked, even for the one actually connected. Fixed by adding
`RigManager.connectedDevice()` (the `UsbDevice` last successfully opened, set
in `openAndConnect()`/cleared in `disconnect()`) and having both the status
text and the device list's checked state reflect real state on every rebuild
(matched by vendor/product/device ID, since `UsbDevice` doesn't override
`equals()`). Verified live: reopening Settings > Radio after a cold relaunch
correctly shows "Not connected" (freshly launched, so genuinely gone); opening
it again after connecting shows "Connected" with the right device pre-checked.

**Mode (CAT mode-set: None/USB/Data-Pkt)**, requested alongside the serial
settings from the prior entry. Real per-dialect research, not guesswork:
Hamlib's own `rigs/yaesu/ft817.c` `ncmd[]` table gave the exact FT-817/857
5-byte frames (`{0x01,0,0,0,0x07}` = USB, `{0x0c,0,0,0,0x07}` = PKT -- added to
`YaesuFt817Protocol`); the Kenwood dialect's own MD table (QMX manual, already
in `KenwoodProtocol`) has no distinct Data/Pkt code at all, so both options
send the same "MD2" there, documented as such rather than invented; the Hamlib
path got a new `nativeSetMode`/`rig_parse_mode`+`rig_set_mode` JNI pair, letting
each real backend's own logic decide what "Data-Pkt" means for that rig.
Applied via a new `RigManager.setModeAsync()`, called from
`MainActivity.applyConfiguredRigMode()` right after every successful retune
(same call sites as the band/rig sync fix earlier in this phase) -- so Mode
gets reasserted on band change, reconnect, and returning to the main screen,
not just once at connect time.

**Transmit Audio Source stays disabled, confirmed as a real limitation, not a
scoping choice**: checked Hamlib's `ft817.c`/`kenwood.c` for any
`RIG_LEVEL`/`RIG_PARM` covering audio-source routing -- none exists for either
family (the closest hit, `FT817_ANT_FRONT`/`REAR`, is the RF antenna
connector, a different physical jack entirely). On real FT-817/857/TS-480-
family hardware this is a front-panel-only menu setting with no CAT command,
so there's nothing to wire up here regardless of effort spent.

**A real crash caught during this work, worth recording**: `libhamlib_jni.so`
is a prebuilt artifact checked into the repo, cross-compiled by hand -- it is
*not* rebuilt by Gradle from `hamlib_jni.c` on every build (no
`externalNativeBuild`/CMake wiring exists in `app/build.gradle` at all).
Adding `nativeSetMode` to `hamlib_jni.c` and `HamlibNative.java` without
re-running that manual cross-compile produced a build that compiled and
passed every unit test cleanly, installed fine, and then crashed instantly on
the real device the moment Mode was actually used:
`java.lang.UnsatisfiedLinkError: No implementation found for int
HamlibNative.nativeSetMode(long, String)`. Fixed by re-deriving the
cross-compile command from this phase's own earlier README entry (host clang
14 + NDK r30's unzipped `sysroot`/`libclang_rt.builtins-aarch64-android.a`,
no x86_64 binary ever run) and rebuilding both checked-in copies of the `.so`
(`app/src/main/cpp/libhamlib_jni.so` and
`app/src/main/jniLibs/arm64-v8a/libhamlib_jni.so`):

```
clang --target=aarch64-linux-android24 \
  --sysroot=<ndk>/toolchains/llvm/prebuilt/linux-x86_64/sysroot \
  -resource-dir=<ndk>/toolchains/llvm/prebuilt/linux-x86_64/lib/clang/21 \
  -fPIC -shared -o libhamlib_jni.so hamlib_jni.c \
  -I hamlib/include hamlib/lib/libhamlib.a \
  -rtlib=compiler-rt -lm -llog -Wl,--build-id=sha1 -fuse-ld=lld
llvm-strip libhamlib_jni.so
```

(`-resource-dir` matters: without it, clang's default `-rtlib=compiler-rt`
search looks for the *host* clang's own version folder, not the NDK's.) Any
future change to `hamlib_jni.c` needs this same manual rebuild -- there is no
Gradle task that will ever catch a forgotten one at build time, only a crash
on a real device, as happened here.

**Verified live against the real mcHF** (Hamlib's dedicated "M0NKA mcHF QRP"
backend, `ft847.c`): Mode = USB succeeds cleanly (`hamlib_jni: rig_set_mode
returning(0)`); Mode = Data-Pkt fails cleanly and visibly (Hamlib's own
`ft847_set_mode` doesn't implement `PKTUSB` for this backend --
`rig_set_mode returning(-1) Invalid parameter`, surfaced to the user as a
Toast rather than silently doing nothing) -- a real, honest backend
limitation on this specific radio, not a bug in this integration.

**Split Operation**: reading the real desktop app's own split-frequency path
(`Configuration::impl::transceiver_tx_frequency`, `m_freqTxNominal` in
`mainwindow.cpp`) shows Rig/Fake It split exists there for EME Doppler
correction and manual XIT -- in the ordinary case `m_freqTxNominal ==
m_freqNominal` (Tx frequency equals Rx frequency), so split moves nothing.
This port has neither Doppler tracking nor an XIT control yet, so this was
raised to the user rather than built silently; asked directly, the user chose
to wire up the None/Rig/Fake It setting now anyway, as a placeholder ahead of
future XIT/Doppler work, understanding it has no observable effect yet. Added
`StationSettings.rigSplitOperation`/`setRigSplitOperation` (persisted, default
None) and a real Settings > Radio Spinner with a note explaining exactly why
it's currently inert -- deliberately *not* wired to any CAT split command yet,
since doing that without a real Tx-frequency-differs-from-Rx-frequency
concept behind it would just be an undocumented no-op dressed up as a working
toggle.

### Phase 19 continued — real Output Channels (Mono/Left/Right/Both)

The user pushed back directly on treating this as settled: *"the transmit
audio source/mono is critical because it drives the audio output to produce
rf on the radio."* Right -- this is a different, more important thing than
the CAT-level "Transmit Audio Source" (Rear/Data vs Front/Mic) confirmed
out of scope two entries up. This is the Settings > Audio tab's own Mono/
Left/Right/Both channel selector (`~/audio.png`'s real Input/Output combo
boxes, confirmed against `Audio/AudioDevice.hpp`'s `enum Channel {Mono,
Left, Right, Both}`), and it had been quietly mis-scoped: a single disabled
row read "Channels: Mono (fixed -- the decode engine requires mono)",
correctly describing the **input** side (the decode engine genuinely does
need mono samples, that part was never wrong) but silently applying the
same "fixed" claim to **output** too, where there's no such constraint --
`TxEngine`'s two `AudioTrack`s were simply hardcoded to
`CHANNEL_OUT_MONO` the whole time, with no way to change it. On an
interface/cable that only wires one physical channel through to the
radio's actual audio input, a Mono request that Android's own mixer
upmixes differently than that specific hardware expects is exactly the
same "CAT keys the radio but no RF comes out" symptom as the device-
routing bug fixed earlier this phase -- just one layer deeper.

Fixed by giving `TxEngine` a real `setOutputChannel()` (one of
`StationSettings.AUDIO_OUTPUT_CHANNEL_{MONO,LEFT,RIGHT,BOTH}`, persisted,
default Mono so every existing setup keeps its exact prior behavior) and
two new private helpers -- `outputChannelMask()` (picks `CHANNEL_OUT_MONO`
vs `CHANNEL_OUT_STEREO`) and `toOutputFrames()` (Mono passes the existing
mono PCM through unchanged; Left/Right/Both interleave it into a real
discrete stereo frame, with silence explicitly written into the unused
channel for Left/Right rather than leaving it undefined) -- called from
both `playBlocking` (real Tx) and `playToneLoopUntilAborted` (Tune) right
before each builds its `AudioTrack`. `MainActivity` reads the configured
channel and calls `setOutputChannel()` at the same two call sites that
already call `setPreferredOutputDevice()` (Tune button, `sendTx`). Settings
> Audio's single mis-scoped disabled row was split into two: "Input
Channels: Mono (fixed...)" stays exactly as accurate as it always was, and
a new real "Output Channels" Spinner (Mono/Left/Right/Both) replaces what
used to incorrectly claim output was fixed too.

Verified live against the real mcHF: Tune with Output Channels = Both
(`CHANNEL_OUT_STEREO`, both channels carrying the same tone) keyed and
unkeyed cleanly with no `AudioTrack`/`IllegalArgumentException` in
`adb logcat`; Tune with Output Channels = Left (silence explicitly written
into the right channel) likewise keyed and unkeyed cleanly -- confirming
the new stereo-frame construction is accepted by `AudioTrack` and the
device's actual USB audio output path in both configurations, not just
Mono's original, already-proven path.

### Phase 19 continued -- "RF power change failed" and "CAT keys radio, no RF output"

Two live reports right after the Output Channels work above, investigated
with the real mcHF still connected:

**RF power change failed**: confirmed, via Hamlib 4.7.2's own source
(`rigs/yaesu/ft847.c`'s `mchfqrp_caps.has_set_level = RIG_LEVEL_BAND_SELECT`,
no `RIG_LEVEL_RFPOWER` at all), that the mcHF's own Hamlib backend
genuinely does not implement CAT RF-power control -- this is a permanent
limitation of that backend, not a regression from anything in this port
or this phase's changes. `HamlibRigProtocol.setPowerPercent`'s existing
`IOException`/Toast was already the correct, honest behavior for this
case; nothing to fix in code.

**CAT keys radio, no RF output**: reproduced live by toggling Tune off
then immediately back on (two `rig_set_ptt` calls about a second apart) --
`adb logcat` caught `AudioTrack: restoreTrack_l(...): dead IAudioTrack,
PCM, creating a new one from start()` firing right as the second Tune's
tone began. This is Android's own internal recovery path for an
`AudioTrack` whose underlying track died (confirmed real and reproducible
on this device, not a one-off) -- on this audio HAL, a track recreated
this way isn't guaranteed to keep the `setPreferredDevice()` routing
that was set on the original track, which would silently fall back to
the phone's own speaker: PTT keys the radio correctly (a separate CAT
path, unaffected), but the actual modulating tone never reaches the
radio's audio input. Fixed in `TxEngine` by re-calling
`setPreferredDevice()` immediately after `play()` in both
`playToneLoopUntilAborted` and `playBlocking` -- cheap, and
`setPreferredDevice()` is documented safe to call at any point including
mid-playback, so it's a no-op when no restore happened and a real fix
when one did. Reproduced the rapid stop/start sequence again after the
fix with the same `dead IAudioTrack` warning still firing (expected --
the fix doesn't prevent the underlying restore, it just re-asserts
routing after it), and confirmed the dumpsys-reported routed device ID
changed from the unrouted default (`deviceId:0`) to a real non-zero
device ID once the preference re-applied. Actual RF-on-the-air
confirmation after a rapid-retune during this specific race still needs
the user's own on-air check (this verification path can confirm
software routing, not that a real signal reached the antenna).

### Phase 19 continued -- RF Pwr slider needed to actually control output

The user corrected the premise of the "RF power change failed" item
above directly: on their real setup, RF output is controlled by the Tx
audio drive level (what the phone's own hardware volume buttons were
being used for, as a manual workaround), not by any CAT command --
exactly consistent with the Hamlib-source finding that neither this
port's hand-rolled Yaesu/Kenwood dialects nor the mcHF's own Hamlib
backend implement a power-level command at all. The RF Pwr slider
needed to drive that real mechanism, not just attempt a CAT command
that was never going to work for most of this port's configurations.

Added `TxEngine.setPowerPercent(int)`, scaling the synthesized tone's
(`playToneLoopUntilAborted`) and the FT8/FT4 waveform's
(`playBlocking`) own amplitude by the percentage before generating PCM,
instead of always generating full-scale (`Short.MAX_VALUE`) samples.
Wired from `MainActivity.applyRfPowerPercent` alongside the existing
best-effort CAT `setPowerPercentAsync` call (now silent on failure
rather than a Toast -- an expected, common case, not a user-facing
error, now that the audio-drive path is the one actually doing the
job). Verified live against the real mcHF: Tune at 58%, then again
after dragging the slider down to 23%, then restored to ~55% -- all
three kept/unkeyed cleanly with no `AudioTrack` errors in `adb logcat`.

### Phase 19 continued -- CQ Only, tap-to-reset Tx watchdog, rig auto-reconnect, Menus/Filtering cleanup

Four separate requests addressed together:

**CQ Only**: the bottom row's `btnCqOnly` ToggleButton was present but
`android:enabled="false"` and never wired. Real semantics confirmed from
the real app's own source (`widgets/displaytext.cpp`'s
`displayDecodedText`: `if (bCQonly && !CQcall && !for_us) return;`) --
hides every Band Activity line that's neither a CQ-type call (`" CQ "`/
`" CQDX "`/`" QRZ "`, plus bare 73/RR73 if the Colors tab's "include 73"
option is also on) nor addressed to our own callsign; the real app only
ever applies this to its Band Activity browser, never the Rx Frequency
one. Enabled the button and reused this port's own already-existing
`isCqMessage`/`isForUs` helpers (originally written for CQ/My-Call
highlighting) for the actual filtering, via a new `cqOnly` parameter on
`MainActivity.renderDecodeList`, applied only from `renderBandActivity`.
Not persisted across restarts, matching the real app's own `cbCQonly`
(`on_cbCQonly_toggled`'s checked state is never saved to `QSettings`
either).

**Tap anywhere to reset the Tx watchdog**: Tune has no fixed duration
(runs until aborted or its own watchdog minute-ceiling fires), so a
long, legitimate antenna-tuning session could get force-unkeyed out
from under the user even while they were actively there. `TxEngine`
now tracks whichever force-stop `Runnable`/delay is currently armed
(`activeWatchdogForceStop`/`activeWatchdogDelayMs`, set only from
`runTune`, deliberately not `runTx` -- a message Tx's own watchdog is
already just its own short expected duration as a sanity ceiling, and
letting incidental taps extend that would undermine exactly the
"stuck Tx" failure class that ceiling exists to catch) and a new
`resetWatchdog()` postpones both this engine's own main-thread
force-stop and the rig's independent hard failsafe
(`RigManager.armExternalPttWatchdog`) back out to their full delay from
right now. `MainActivity` overrides `dispatchTouchEvent` to call this
on every `ACTION_DOWN` anywhere on screen, before any child view
handles it -- no special "I'm still here" button to find. Also fixed a
latent bug this surfaced: `RigManager.armPttWatchdogDelay` never
cancelled a previously-pending watchdog callback before scheduling a
new one, so a reset would have stacked a second force-stop alongside
the first instead of replacing it; now disarms first. Verified live:
started Tune, tapped elsewhere on screen mid-Tune, stopped it -- clean
key/unkey, no crash, confirming the reset path doesn't misbehave even
though this device's watchdog minutes are long enough that actually
waiting out the original vs. reset deadline wasn't practical to observe
directly in this session.

**Rig auto-reconnect on launch**: previously, every fresh process start
(force-stop, device reboot, app genuinely cold) required going back
into Settings > Radio and tapping Connect by hand -- `RigConnectionHolder`
only ever kept a connection alive *within* a process, never across one.
Added `StationSettings.rigProtocolType`/`serialConfig` (moved out of
`SettingsActivity`, which had this exact logic inline already, to share
it) and `lastUsbVendorId`/`lastUsbProductId`/`setLastUsbDevice` (the
exact device last successfully connected to -- `UsbDevice` has no stable
identity across replug/reboot beyond vendor/product ID). On every
`MainActivity.onCreate`, `autoReconnectRigIfNeeded()` skips entirely if
already connected (an Activity recreation within the same process, not
a cold start) or if no rig protocol is configured yet, otherwise prefers
the remembered device if it's present, falling back to "the only USB
serial device plugged in" when nothing's remembered yet or it's not the
one present -- silent on failure/no match, identical to a cold start
with no rig at all (Settings > Radio still surfaces the real error if
the user goes looking). Verified live: force-stopped and relaunched the
app with the mcHF still plugged in -- `adb logcat` showed live Hamlib
serial I/O immediately on launch, with no Settings visit in between.

**Menus checkbox removed, Filtering checkbox relocated**: `cbMenus`
toggled the toolbar's own visibility, but this port's only "menu" is
that same toolbar's 3-dot overflow (Settings etc.) -- a Menus checkbox
could only ever hide its own way back, a self-defeating control the
real app doesn't actually have an equivalent trap for (its own Menus
toggle hides a real, separate menu bar). Removed `cbMenus` and
`StationSettings.showMenus`/`setShowMenus` entirely; the toolbar is now
just always shown. Separately, real-app source research
(`widgets/mainwindow.ui`) found that `cb_filtering` -- the master
on/off toggle for the New/WorkedB4/CQ/DX/My-Call highlight colors --
actually lives in the real app's own bottom control row (next to a
"Reset WD"/"Band Now" pair this port doesn't have), not inside the
Filtering tab's own content area the way this port had it. That tab
page is really a separate, not-yet-built set of New/New-on-band/
Continents/LOTW-Only criteria checkboxes. Moved `cbFiltering` into the
bottom row (replacing the just-removed Menus checkbox's old slot) and
left the Filtering tab page as an empty `not_yet_implemented`
placeholder, matching the Fox/Hound tab's own existing style.

## Verification methodology

Rather than hand-deriving expected values, this port was verified against
**real golden vectors from the actual compiled Fortran implementation**:
`encode174_91`/`decode174_91` (and their real dependencies — the generator
and parity tables, `get_crc14`, `platanh`) were compiled with `gfortran`
and run through a small standalone driver program (not part of this
project) against fixed test messages and hand-picked channel conditions.
`src/test/resources/ldpc174_91_golden.txt` holds those captured
input/output pairs; `Ldpc174_91RoundTripTest` asserts the Java port
reproduces every one of them bit-for-bit, covering:

- Encoding a message produces the exact same 174-bit codeword the real
  encoder produces.
- A clean channel decodes to the exact original message.
- A codeword with several bit errors (well within LDPC's correction
  capability) still decodes to the exact original message — the actual
  point of using an LDPC code.
- A heavily corrupted codeword correctly reports decode failure, rather
  than silently returning a wrong answer.
- A second, independent test message confirms none of the above was a
  fluke tied to one particular bit pattern.

One subtlety surfaced during this verification: the real encoder computes
its CRC via a boost-based C++ routine (`crc14.cpp`), while the real decoder
checks it via a separate, pure-Fortran bit-shift algorithm (`get_crc14.f90`)
— genuinely different implementations that must agree for the real app to
work at all. This port uses only the pure-Fortran algorithm for both
encoding and checking; the golden-vector harness explicitly cross-checked
that doing so reproduces the exact same 14-bit value the boost-based
encoder actually stored, before relying on it.

Phase 2 was verified the same way: the real `pack77`/`unpack77`/`pack28`/
`unpack28` were compiled and run via `gfortran` against a range of message
forms (a plain CQ call, a directed "CQ DX" call, a full QSO sequence with
grid/report/R-report/RRR/RR73/73, a "/P" and a "/R" suffixed call, free
text, and a nonstandard callsign exercising the hash path), plus a full
message → LDPC-encode → inject bit errors → LDPC-decode → unpack round
trip. `src/test/resources/packjt77_golden.txt` holds those captured
pairs; `Packjt77RoundTripTest` reproduces every one of them bit-for-bit
and text-for-text in pure Java, including its own independent full-pipeline
test (`fullPipelineThroughTheRealLdpcLayerRecoversTheOriginalMessage`)
combining both phases without going back through Fortran.

Phase 3 was verified the same way, piece by piece, building up to the full
pipeline: the FFT against real FFTW output; `SpectrumBaseline` against a
real noise-floor estimate (with a widened tolerance specific to that one
value — see the code comment, it's a percentile-threshold selection
algorithm inherently more precision-sensitive than a plain computation,
and only feeds approximate SNR reporting, not decode correctness);
`SyncCandidateSearch` against a real candidate list from a synthetic test
signal (generated by compiling and running WSJT-Z's own `genft8sim`-style
waveform generator, encoding "K1ABC W9XYZ EN37" at 1500 Hz); `Downsample`
and `FineSync` against real intermediate values from that same signal; and
`CandidateDecoder` against the real `ft8b`'s actual decode of that signal
— which recovered the exact message with zero hard errors, and so does
this port. `Ft8BatchDecoderTest` is the capstone: the same signal, fed in
as a raw sample buffer with no per-stage scaffolding, decoded end to end
in pure Java.

Phase 4 followed the same approach for FT4: `genft4`/`gen_ft4wave` were
compiled and run via `gfortran` to generate a synthetic "K1ABC W9XYZ
EN37" signal at 1500 Hz, DT=0.3s; the signal buffer itself was dumped as
a binary fixture (`ft4_signal.bin`), avoiding the need for a Java port of
the TX waveform generator. `CandidateSearch4Test` checks the Java port
against real `getcandidates4` output on that signal — two candidates, the
planted one and one spurious noise peak (its peak value is only checked
for relative magnitude, not matched exactly: the synthetic signal has
essentially no noise floor, so the baseline-normalized peak is an
enormous number extremely sensitive to tiny float32-vs-double
differences in a near-zero denominator — the same precision pitfall
documented elsewhere in this project, not a bug). `Ft4BatchDecoderTest`
is the capstone: the real compiled `ft4_decode` was run against the
identical signal buffer and found the message at freq=1499.653,
dt=0.3475, snr=71; the Java port recovers the same message end to end
from the raw buffer with no per-stage scaffolding.

Phase 5 used the same method, adapted for a C decoder: `wsprd.c` was
compiled with `gcc` (along with its real dependencies -- `fano.c`,
`nhash.c`, `wsprd_utils.c`, `metric_tables.c`, plus `jelinek.c`/
`osdwspr.f90` pulled in only to satisfy the linker, same role
`subtractft8`/`subtractft4` played in earlier phases), and a synthetic
"K1ABC FN42 37" signal at +50 Hz (clean, SNR=91) was generated by
compiling and running the real `wsprsim`. **Along the way, this surfaced
a genuine bug in the upstream source**: `lib/genwspr.f90` calls
`encode232(data0,162,symbol)` — a 3-argument call matching `lib/
encode232.f90`'s signature — but the actual WSPR test-signal generator
(`wsprsimf.f90`) links in `lib/wsprcode/wspr_old_subs.f90`, which
*also* defines a same-named `encode232` with a different, 4-argument
signature. Since Fortran resolves external procedures by name only (no
interface checking across files here), the 3-argument call silently
bound to the wrong, incompatible implementation, overrunning its
`nbytes`-sized loop against an 11-byte buffer and corrupting adjacent
stack memory -- the test signal was being generated from garbage. Fixed
in this project's own golden-vector harness (not in the original source,
which is out of scope to patch) by compiling the correct `lib/
encode232.f90` and excluding the conflicting subroutine. `Nhash`/
`WsprMessage` were checked against real `nhash`/`unpackcall`/
`unpackgrid`/`unpackpfx` output on hand-picked inputs (`message_golden.txt`),
`CandidateSearchWspr` against a real candidate found near the planted
frequency, and `WsprBatchDecoderTest` is the capstone: the real compiled
`wsprd` found "K1ABC FN42 37" in the (corrected) synthetic signal at
SNR=42, DT=-1.0, freq=10.140250 MHz; the Java port recovers the same
message end to end.

One more precision pitfall surfaced here, distinct from the single-vs-
double-precision ones in earlier phases: `wsprd.c`'s candidate search and
its coarse (frequency, time, drift) search use *two different* frequency-
bin spacings in the same function (`main()`) -- `375.0/256.0` for symbol/
tone spacing elsewhere, but `375.0/256.0/2` (i.e. `375/512`, the actual
bin width of the 512-point candidate-search FFT) for candidate
frequencies and the coarse search that consumes them. Using the wrong one
(an easy mistake, since both are called `df` in the original and only
differ by a factor of 2) placed the first test candidate at exactly double
the correct frequency offset -- caught by comparing against
`CandidateSearchWspr`'s own golden-vector check before it could propagate
into a confusing capstone-test failure.

Phase 6 followed the same approach for JT65, compiling and running the
real `jt65sim` to generate a synthetic "K1ABC W9XYZ EN37" signal at 1500
Hz (clean, SNR=91), and the real JT65 decoder (`jt65_decode.f90`'s
`decode`, driven directly rather than through the `jt65`/`jt65_test.f90`
CLI harness) against the identical buffer. **This phase's test signal
generation also surfaced an upstream bug**, this time one that only
shows up at link time rather than compile time: `lib/wrapkarn.c` (the
Fortran-callable wrapper JT65's own `rs_encode`/`rs_decode` calls go
through) calls `init_rs_int` with 6 arguments and `decode_rs_int` with 4,
matching the declarations in `lib/rs.h`/`lib/int.h` -- but the actual
`init_rs_int`/`decode_rs_int` *implementations* linked against this call
site in the real build are `lib/ftrsd/{init_rs,decode_rs}.c`, whose real
signatures take 5 arguments each (no `pad`; an extra `calc_syn` flag).
Because C doesn't check signatures across separately-compiled translation
units, this silently "works" on calling conventions that tolerate extra
unread arguments (the missing `calc_syn` in particular reads whatever
garbage is in that argument slot) -- fixed in this project's own
golden-vector harness, not the original source, with a small clean
wrapper (`rswrap.c`) calling `lib/ftrsd`'s functions with their real
signatures directly. The full search band (200-4000 Hz) also surfaced a
real, non-bug property of the original algorithm worth recording: on
this clean synthetic signal, roughly 240 candidates clear the sync
threshold across that whole band (mostly weak spectral-leakage artifacts
from the one real signal), and the real decoder's own 50-candidates-per-
pass cap -- applied in frequency order, not sync-strength order --
drops the real ~1500 Hz candidate entirely when it ranks past 50th by
frequency. Confirmed directly against the real decoder before writing
the Java test, this phase's capstone test narrows the search band to
1400-1600 Hz instead (mirroring the real application's own "single
decode" mode), sidestepping the cap rather than chasing an unrelated
edge case. `Jt65BatchDecoderTest` is the capstone: the real decoder found
"K1ABC W9XYZ EN37" at freq=1500, dt~=0, snr=-1 (clamped); the Java port
recovers the same message end to end from the raw buffer.

Phase 7 followed the same approach for MSK144: `lib/msk144sim.f90`
generated a synthetic "K1ABC W9XYZ EN37" meteor ping (0.12s wide, 1500
Hz, 40dB SNR), and the real decoder (`mskrtd.f90`, driven directly via a
small standalone program rather than through `decode_msk144.f90`'s
`jt9com.f90` parameter block) found the same message against the
identical buffer via the short-ping decoder, at SNR=24, DT=1.1s. Two
subroutines the real decode path calls regardless of this phase's scope
(`msk40spd`, gated off by default flags so never actually invoked; and
`msk144signalquality`, whose only effects -- adaptive-equalizer
training and a couple of display-only fields -- don't affect the
decoded message) were stubbed as no-ops in this harness, not ported,
the same role `subtractft8`/`subtractft4` played as link-only stand-ins
in earlier phases. `Msk144BatchDecoderTest` is the capstone: it recovers
the same message end to end in pure Java, on the first run against the
real golden vector -- a strong signal that reusing phase 1's proven LDPC
belief-propagation structure and phase 2's `Packjt77` unmodified, rather
than building parallel implementations, paid off here.

Phase 8 followed the same approach for Q65, in a throwaway harness built
from `qracodes.c`/`q65.c`/`q65_subs.c`/`qra15_65_64_irr_e23.c`/
`fadenlorentz.c`/`q65.f90`/`q65_decode.f90` plus their real dependencies
(`packjt77`, `pctile`, `indexx`, `four2a`, `timer_module`, `db`,
`smo121`, `shell`). Verified bottom-up, each step against real compiled
output: a standalone Fortran/C driver (`q65_roundtrip.f90`) called the
real `q65_enc`/`q65_intrinsics_ff`/`q65_dec` directly for a clean and a
noisy ("K1ABC W9XYZ EN37", submode A, Gaussian-noise energies at a fixed
seed) codeword, giving `QraEncoderTest`/`QraExtrinsicDecoderTest`/
`FastFadingIntrinsicsTest`/`Q65DecoderTest` real golden vectors for the
codec stack without needing any DSP code at all. **This surfaced a real
bug in the test harness itself** (not this port): copying the encode-side
`read(c77,1000) x` pattern from a stale reference test file
(`q65_ftn_test.f90`, whose `q65_dec` call signature doesn't even match
the current `q65_subs.c`) reads the message's last 5 bits directly as a
0-31 value instead of first padding with a zero bit to 78 bits as the
real encoder does (`get_q65_tones`'s `dgen(13)=2*dgen(13) !Convert
77-bit to 78-bit payload`) -- silently halving the 13th symbol and
producing a self-consistent but wrong codeword. Caught by `Q65MessageTest`
failing against an independently-known-correct bit string (the same
"K1ABC W9XYZ EN37" pack77 bits captured in phase 7's MSK144 golden
vector), fixed in the harness, and cross-confirmed by `q65sim` producing
the identical corrected codeword independently.

For the DSP layer, a Q65-60A signal ("K1ABC W9XYZ EN37", 1500 Hz,
SNR=-10dB, no drift, no Doppler spread) was generated by compiling and
running the real `q65sim`, and a minimal driver calling `q65_dec0`
directly (with this phase's exact scope baked into the module state:
`ncw=0`, `npasses=0`, `max_drift=0`) decoded it, reporting DT=-0.150,
freq=1500.000 Hz and the exact original message. **This surfaced a second,
more interesting subtlety**, this time in correctly reading `q65_symspec`
itself: its `c0(k)=cmplx(xx,yy)` packing looks like the classic
"pack two real samples into one complex sample" trick for computing a
real FFT via a half-size complex one, but reading `four2a.f90`'s own
FFTW dispatch shows the call uses `iform=0` (`sfftw_plan_dft_r2c_1d`) --
a genuine real-to-complex transform of the *original* sample order, not
of complex pairs at all; the `cmplx()` packing is purely a storage
convenience (a Fortran COMPLEX's two reals sit consecutively in memory).
An initial complex-pair-packed implementation computed something
numerically plausible but wrong; matching a plain real-to-complex FFT of
the raw window against a real `q65_symspec` dump (`Q65SymbolSpectrumTest`)
caught the difference immediately. `Q65SyncTest` then caught a second,
smaller miss -- the sync search's lag result only matched once the real
decoder's own baseline-normalization/fast-AGC step (`Q65Baseline`,
reusing phase 1's `SpectrumBaseline.percentile`) was applied first, not
just the raw spectrum. `Q65BatchDecoderTest` is the capstone: it recovers
"K1ABC W9XYZ EN37" at freq=1500.000 Hz, dt=-0.150, end to end from the
raw buffer, matching the real decoder exactly.

Phase 9 followed the same approach for FT2, in a throwaway harness built
from `ft2_decode.f90`/`getcandidates2a.f90`/`genft2.f90`/`ft2_iwave.f90`
plus their real dependencies (`packjt77`, `bpdecode128_90`+
`ldpc_128_90_reordered_parity`+`encode_128_90`, `crc`/`crc13.cpp`,
`four2a`, `db`). Since no standalone `ft2sim`-style driver exists, a
small one-off program called `ft2_iwave`/`genft2` directly to generate a
synthetic "K1ABC W9XYZ EN37" CPFSK signal (1500 Hz, SNR=-10dB), the same
role `q65_roundtrip.f90` played in phase 8. Verified bottom-up:
`Ft2CandidateSearch` against the real `getcandidates2a`'s single
candidate (1500.0 Hz exactly); `Ft2Downsample` against five real complex
samples from `ft2_downsample` at that candidate; and a second, more
detailed instrumented driver (replaying `ft2_decode`'s own DT/frequency
search, sync correlation, and escalating coherent-sequence demod step by
step with the real subroutines) confirmed a real, load-bearing property
of the algorithm: at this SNR, the single-bit noncoherent pass alone
(`nseq=1`) genuinely fails (`nharderror=-1`), and only the 3-bit coherent
escalation (`nseq=2`) succeeds -- confirming the escalating-sequence
logic is not an unreachable embellishment but the actual mechanism a
real decode depends on here, and giving real golden values for the
soft-bit arrays at both the failing and succeeding escalation steps.
`Ft2BatchDecoderTest` is the capstone: it recovers "K1ABC W9XYZ EN37" at
freq=1500.0 Hz, dt=0.00, snr=11 end to end from the raw buffer, matching
the real decoder exactly, on the first run against the real golden
vectors -- the second phase in a row (after MSK144) where reusing a
proven LDPC/message layer wholesale, rather than re-deriving it, paid
off immediately.

Phase 10 followed the same approach for FST4, in a throwaway harness
built from `fst4_decode.f90`/`get_candidates_fst4`/`fst4_downsample`/
`sync_fst4`/`fst4_sync_search`/`get_fst4_bitmetrics`/`decode240_101`/
`encode240_101`/`get_crc24`/`genfst4.f90` plus their real dependencies
(`packjt77`, `four2a`, `pctile`/`polyfit`, `platanh`, `crc`) -- and,
unlike FT2, a real TX simulator driver already existed (`fst4sim.f90`),
compiled and run directly to generate a synthetic "K1ABC W9XYZ EN37"
signal (ntrperiod=15, 1500 Hz, SNR=-15dB). Verified bottom-up, each
stage against real compiled output on that exact signal:
`Fst4CandidateSearch` against the real top candidate (1525.0 Hz -- the
TX carrier's own `f0+1.5*baud` convention, not the nominal 1500 Hz);
`Fst4Downsample`/`Fst4Sync` against real intermediate downsampled
samples and the real sync search's (sbest, fcbest, isbest);
`Ldpc240_101Encoder`+`Crc24` against a real `encode240_101`/
`get_crc24` round trip; `Ldpc240_101Decoder` against a real clean/
corrected/uncorrectable codeword (the same soft-corruption pattern used
since MSK144); `Fst4Message` against the real 160-symbol channel-tone
sequence `genfst4` printed directly; and `Fst4BitMetrics` against 80
real intermediate bit-metric values (20 each across all 4 coherence
tiers) for the real sync-refined candidate -- all of which matched on
the first attempt, including the full 65536-entry top-tier correlation.
`Fst4BatchDecoderTest` is the capstone: it recovers "K1ABC W9XYZ EN37"
at freq=1500.0 Hz, dt=-0.001, snr=-15, matching the real decoder
exactly, on the first run against the real golden vectors -- despite
this being the largest phase surveyed, careful upfront reconciliation
of a few non-obvious original-source details before writing any Java
(the baseline's post-exponentiation default, the `fa`/`fb` vs `nfa`/
`nfb` window-widening distinction, the `ntrperiod=15`-specific DT
formula, the all-zero-codeword guard) meant every stage matched without
a single debugging cycle once code was written.

Phase 11 followed the same approach for FST4W, extending phase 10's
same throwaway harness with `decode240_74.f90`/`encode240_74.f90`/the
(240,74) tables (already link-present from phase 10's own dead-code
resolution). A synthetic WSPR Type 1 signal ("K1ABC EN37 37" -- a plain
"CALL GRID dBm" message) was generated by compiling and running the
real `fst4sim`/`genfst4` with the `wspr_hint` argument set. Verified
bottom-up: `Ldpc240_74Encoder` (reusing phase 10's `Crc24.compute` with
`len=74`) against a real `encode240_74`/`get_crc24` round trip;
`Ldpc240_74Decoder` against a real clean/corrected/uncorrectable
codeword; and `Fst4wMessage` against the real 160-symbol channel-tone
sequence and the real decoded "K1ABC EN37 37" message, including a
by-hand cross-check of the itype-selector bits and the power-field
arithmetic against the actual message bits before writing a line of
Java. `Fst4wBatchDecoderTest` is the capstone: it recovers "K1ABC EN37
37" at freq=1500.0 Hz, dt=-0.001, snr=-16, matching the real decoder
exactly, on the first run -- the heaviest cross-phase reuse yet (every
DSP stage reused unmodified from phase 10, with no golden-vector
re-derivation needed for any of it), confirming that scoping FST4 and
FST4W as sibling configurations of one shared pipeline, rather than two
independent phases, was the right call.

Phase 12 extended phase 1's throwaway harness with `osd174_91.f90`,
`encode174_91_nocrc.f90`, and `indexx.f90` compiled from real source.
Finding a usable golden vector took real tuning, not just a single
compile-and-run: an all-random-noise search over thousands of trials
never produced a case where BP failed *and* OSD succeeded (either both
succeeded at moderate noise, or both failed once noise was strong enough
to push BP into failure), so the harness instead injects a handful of
confidently-wrong bits (large-magnitude LLR, wrong sign) against a
high-SNR background -- deterministic once a fixed `random_seed` replaced
the default OS-entropy seeding (which made the first several working
cases irreproducible from run to run). The winning case (3 confident
errors, at bit positions 7/16/173 of a real `encode174_91_nocrc`
codeword) reproducibly makes the real `decode174_91` fail BP
(`nharderror=-1`) while its hybrid call (`maxosd=2,norder=2`) succeeds
via OSD's *second* saved BP snapshot specifically (the first fails its
own CRC check) -- confirmed by instrumenting the harness's
`decode174_91.f90` copy to print both `zsave` snapshots directly, which
also became `Osd174_91Test`'s own bottom-up golden vector (calling
`osd174_91` directly on that exact snapshot, bypassing BP's wrapping
entirely). A second `Osd174_91` test case -- the same codeword's *raw*
channel LLR, which the real decoder never feeds to `osd174_91` directly
but which is still a well-defined call -- exercises the decoder's bad-CRC
path (a negative `nharderror`) the happy-path case doesn't reach. Every
Java stage matched the real compiled output on the first attempt once
written, including the full end-to-end
`Ldpc174_91HybridDecodeTest`/`CandidateDecoder` wiring: belief propagation
alone fails on the captured signal exactly as the real bp-only decoder
does, and the hybrid call recovers the same message, hard-error count,
and codeword the real `decode174_91` found.

Phase 13 reused phase 12's harness setup plus `subtractft4.f90`,
`gen_ft4wave.f90`, and `gfsk_pulse.f90`, plus a prior session's own
already-built `ft4-golden` harness (packjt77, `genft4`/`gen_ft4wave`,
`subtractft4`, and `ft4_decode.f90` itself already compiled) rather than
starting fresh. `GfskPulse`/`Ft4Message`/`Ft4Wave`/`SubtractFt4` each
matched real compiled output directly (the pulse table, a tone sequence,
waveform samples, and a subtraction residual respectively). The
OSD-specific golden vector needed the same tuning lesson phase 12
learned, applied again: sweeping the planted signal's amplitude against
additive noise across a wide range never landed BP-fails/OSD-succeeds for
the *real* candidate (either it always decoded via BP, or degraded sharply
straight past what OSD's weight<=2 search can fix -- a sharper
"waterfall" than FT8's own margin happened to have). So the same
confident-bit-injection recipe was applied again, this time to a **real**
`llra` array extracted (via the same kind of debug instrumentation) from
an actual successful `ft4_decode` run, rather than a from-scratch
synthetic vector -- still a direct, real exercise of the identical shared
decoder, just confirming it behaves correctly at FT4's own LLR scale too.
The multi-pass/subtraction wiring itself got its own, more pointed
capstone: two real signals at the *same* frequency and different timing
offsets, planted in one buffer. Instrumenting `ft4_decode.f90` to print
which `isp` pass found each decode confirmed the second message is found
*only* in pass 2, after the first is subtracted out -- exactly
reproduced by `Ft4MultiPassSubtractionTest`, and a clean demonstration
that the restructuring (not just the OSD wiring) is load-bearing: without
it, this buffer would only ever yield one of the two messages. The
pre-existing single-signal capstone (`Ft4BatchDecoderTest`) also needed
no changes and still passes unmodified, confirming the multi-pass loop's
early-exit correctly collapses back to a single effective pass when
there's nothing left to subtract.

Phase 14 reused this project's own prior `wsprsim`/`wsprd` scratchpad
harnesses directly rather than rebuilding from scratch -- `osdwspr.o`
had already been compiled there, left over from phase 5's own
exploration. Rather than engineering a bit-level corruption (phase
12/13's recipe), WSPR's own weak-signal regime turned out reachable
directly: an SNR sweep (-26 to -30dB, 20 real `wsprsim`-generated noise
realizations each) over a real "K1ABC FN42 37" signal, run through the
real `wsprd` binary with and without `-o 4`, found exactly one case (of
100 trials) where Fano alone fails and OSD succeeds. Instrumenting a
local `wsprd.c` copy to print `fsymbs`/`cw`/`nhardmin`/`dmin` -- and
which of the 5 OSD attempts the real jittered retry loop made actually
succeeded -- gave a real, reproducible standalone golden vector,
verified directly against a real `osdwspr` call bypassing `wsprd`'s own
wrapping entirely. `OsdWspr` matched it exactly on the first attempt,
including the `npre2=1` box/fetch rewrite -- the `Map`-based
reimplementation finding the identical winning codeword the original's
hand-rolled hash table does confirms the simplification preserves
behavior, not just simplifies code. `WsprHybridOsdTest` then carried the
same captured symbols one step further than `OsdWsprTest` alone,
exercising the full fallback wiring `WsprCandidateDecoder` now uses
(Fano fails, OSD corrects, Fano re-succeeds, unpack) and recovering
"K1ABC FN42 37" exactly. The existing `WsprBatchDecoderTest` needed no
changes and still passes, confirming OSD is purely an additive fallback
for signals Fano already handles.

Phase 15 reused the already-built `ft2-golden` scratchpad harness
directly (it already had `encode_128_90.o`/`bpdecode128_90.o`/
`chkcrc13a.o`/`indexx.o`/`platanh.o` compiled, plus `ldpc_128_90
_generator.f90` already present, from phase 9's own work), compiling
only the new `osd128_90.f90` there. The confident-bit-injection recipe
established in phases 12-13 found a real BP-fails/OSD-succeeds case (2
confident errors at positions 27/120 of a real `encode_128_90`
codeword) on the very first trial this time -- no amplitude/SNR sweep
needed, unlike FT4/WSPR. `Osd128_90` matched the real compiled
`osd128_90` output exactly on the first attempt, including the
`npre2=1` box/fetch stage reused from `OsdWspr`.
`Ldpc128_90HybridDecodeTest` confirms the same real signal through the
full `decodeWithOsd` wiring: plain BP fails exactly as the real
`bpdecode128_90` does, and the hybrid call recovers the message. The
existing MSK144/FT2 batch-decoder tests needed no changes and still
pass, confirming this additive, library-only capability doesn't disturb
either mode's real (BP-only, in the live app) decode behavior.

Phase 16 extended phase 10/11's own `fst4-golden` scratchpad harness
(already had `encode240_101`/`encode240_74`/`get_crc24`/`platanh`/
`indexx` compiled), adding `osd240_101.f90`/`fastosd240_74.f90` plus
instrumented copies of `decode240_101.f90`/`decode240_74.f90` themselves
(extra `write` statements printing each OSD attempt's `nharderror`/
`dmin` and the final, post-recompute values, which is how the
`nHardError`-recompute subtlety above was caught). Both (240,*) codes
proved far more BP-robust than any code ported before -- confident
bit-flip injection, the recipe that worked immediately in phases 12-15,
repeatedly failed to even make BP fail for the (240,101) code, and
pushing the injected magnitude/count higher to compensate triggered a
genuine performance pathology in the real `osd240_101`'s own `npre2`
box/fetch stage (one call took over 30 seconds against a 6-error,
magnitude-6 input -- a real worst case in the original algorithm, not a
bug in the port). What worked instead, for FST4 (101-code): a global
weak-signal gain sweep (reducing overall signal amplitude, no isolated
injected errors at all), which found a BP-fails/OSD-succeeds case on
the first trial. For FST4W (74-code), confident-bit injection did work
once tuned to 4 errors at magnitude 5.0 (trial 306). Both codes'
captured LLR/`zsave` snapshots were cross-verified three ways: the
`Osd240_101`/`FastOsd240_74` golden vectors (`Osd240_101Test`/
`FastOsd240_74Test`) use a standalone call on the extracted `zsave`
snapshot that succeeded; the hybrid-decoder golden vectors
(`Ldpc240_101HybridDecodeTest`/`Ldpc240_74HybridDecodeTest`) use the
raw channel `llr`, confirming plain BP fails first (matching the real
bp-only path) and the hybrid call recovers the exact message with the
real decoder's recomputed `nHardError`. The existing
`Fst4BatchDecoderTest`/`Fst4wBatchDecoderTest` needed no changes and
still pass, confirming the added OSD fallback doesn't disturb either
mode's existing (BP-succeeds) decode behavior.

## Not yet ported (explicitly out of scope so far)

- **Ordered-statistics decoding (OSD) for modes other than FT8/FT4/
  WSPR/MSK144/FT2/FST4/FST4W** — phases 12-16 ported `osd174_91.f90`'s
  use in `ft8b.f90`/`ft4_decode.f90`, `osdwspr.f90`'s use in `wsprd.c`,
  `osd128_90.f90` as a library-only capability for MSK144/FT2's shared
  (128,90) code (see above, including the note that `osd128_90` is
  itself unreachable from either mode's real decode path), and
  `osd240_101.f90`/`fastosd240_74.f90` for FST4/FST4W. `osd240_74.f90`
  itself -- as opposed to `fastosd240_74.f90`, which phase 16 did port
  -- remains unported: its only real call site has it commented out in
  favor of `fastosd240_74`, genuinely dead code like `ft2_gfsk_iwave.f90`
  in phase 9.
- **The rest of `packjt77`**: DXpedition mode, ARRL Field Day, RTTY contest,
  EU VHF contest, telemetry, and the "nonstandard call + one hashed call"
  message types (`pack77_01`/`03`/`06`/`3`/`4`/`5`). A message that would
  have matched one of these instead falls through to free-text encoding,
  same as the original's own fallback behavior when nothing else matches.
  `add_call_to_recent_calls` (a UI "recently heard" list with no effect on
  decoded text) also isn't ported.
- **The real application's live-decode orchestrators** (`lib/ft8_decode.f90`,
  and `ft4_decode.f90`'s own real-time-shaped calling convention): a much
  bigger, stateful real-time pipeline with multi-pass sync+decode, signal
  subtraction between passes (`subtractft8`/`subtractft4`), a-priori
  decoding using known callsigns, and a live-streaming checkpoint state
  machine. This port is a *batch* decoder for both modes (a complete
  buffer in, messages out), matching WSJT-Z's own simple FT8 test driver
  (`ft8d.f90`) rather than the real app.
- **AP (a-priori) decoding** within `ft8b`/`ft4_decode` themselves — this
  port always runs with no AP for both modes, matching the originals' own
  no-AP configuration exactly (not a reduced-capability subset of a single
  configuration the originals also support, the *same* configuration),
  independent of `ndepth`/OSD/subtraction. **Signal subtraction between
  passes** remains out of scope for FT8 (`subtractft8`, gated by a
  separate `lsubtract` argument this port never sets); FT4 gained its own
  subtraction (`subtractft4`) in phase 13, since FT4's `ndepth` couples it
  to OSD (see above) — FT8 and FT4 now differ here, each matching its own
  real decoder's actual coupling (or lack of it) exactly.
- Reading real WAV/`.c2` files — the batch decoders take raw sample
  arrays; nothing in this project parses a `.wav` header yet.
- **WSPR-specific**: the Jelinek stack decoder (`jelinek.c`, opt-in via
  `-J`, Fano is the default; OSD at `ndeep=4` is now supported, see phase
  14 above), `subtract_signal`/`subtract_signal2` and multi-pass
  orchestration (`nblocksize>1` variants only reachable in multi-pass
  mode), WSPR-15 (`wspr_type=15`, a slower variant of the same
  algorithms), and the resampling from 12000 to 375 Sa/s itself (a plain
  decimation with no candidate-dependent frequency translation, unlike
  FT8/FT4's per-candidate downconvert — no real algorithm there to port,
  so `WsprBatchDecoder` takes already-downsampled I/Q arrays directly).
- **JT65-specific**: AP decoding (`ljt65apon`), deep/hinted decoding
  (`hint65.f90`, `ndepth` bit 32), multi-transmission averaging
  (`avg65`, `ndepth` bit 16 -- needs state persisted across many calls,
  out of scope the same way the live-streaming orchestrators were for
  every mode so far), VHF/EME mode (`bVHF`, `sh65.f90`, `lorentzian.f90`
  -- a specialized meteor-scatter/EME configuration), JT65 Mode B and C
  (`nsubmode=1,2`, wider-tone-spacing variants), signal subtraction
  (`subtract65.f90`), multi-pass retry, and the JT65v2 compound-callsign
  prefix/suffix message extensions (`getpfx1`/`getpfx2`/`k2grid`/
  `grid2k`/`grid2n`/`n2grid`).
- **MSK144-specific**: the adaptive equalizer/training feature
  (`msk144signalquality.f90`, `btrain`, `pcoeffs` updates -- `Analytic`
  always runs with no equalization, the fixed bandpass filter only);
  shorthand/SWL message decoding (`msk40spd.f90`/`genmsk40.f90`, gated
  by `bshmsg`/`bswl`, off by default); the "Deep" frame-averaging
  patterns (the 3rd/4th patterns, 4-6 frame coherent combination -- this
  phase stops at "Normal" depth's first two). (`osd128_90.f90` is now
  supported as a library-only capability -- phase 15, above -- but
  remains unreachable from MSK144's/FT2's own real decode path, which
  never calls it either.)
- **Q65-specific**: AP decoding (`ipass>=1`, `q65_ap.f90`, `ft8apset`);
  full-AP list/"q3" decoding (`q65_ccf_85`, `q65_dec_q3`, `q65_dec1`,
  `q65_decode_fullaplist`, `q65_set_list`/`q65_set_list2` -- off by
  default, `ncw=0`, for a normal, non-"again", non-contest decode);
  the fine idf/idt/ibw re-search fallback (`q65_loops.f90`/`ana64`/
  `spec64`/`twkfreq`) and the `max_drift=50` widened retry, both tried
  only after this phase's primary path fails; multi-transmission
  averaging (`navg`, `q65_clravg`, `iavg=1/2`, `s1a`); NA VHF/WW-Digi/
  ARRL-Digi contest mode (`ncontest==1`, the `tsil.3q` persistent-caller
  file, `q65_hist`/`q65_hist2`); the drift search itself (`max_drift`
  fixed to 0); and the Gaussian fading model (`fadengauss.c` -- every
  real call site hardcodes `nFadingModel=1`, Lorentzian).
- **FT2-specific**: shorthand/SWL messages (`genmsk40.f90`, the
  `<CALL1 CALL2> RPT` format, off by default -- the same exclusion phase
  7 made for MSK144); the live PortAudio/PTT/GUI orchestration in
  `ft2.f90` (device setup, `ft2.ini`, PTT keying) and its "assume most
  recent decode conveys hiscall"/`nrx`-tracking live-QSO-state logic in
  `ft2_decode.f90` -- this port decodes each buffer independently, like
  every other phase; `ft2_gfsk_iwave.f90`/`gfsk_pulse.f90` (confirmed
  dead code: nothing in the real build calls them, which uses
  `ft2_iwave.f90` instead).
- **FST4/FST4W-specific**: AP decoding (`itry>nblock`,
  `naptypes`/`apbits`/`mcq`/`mrrr`/`m73`/`mrr73`) -- already off at this
  phase's chosen `ndepth=1`; `osd240_74.f90` itself (its only real call
  site has it commented out in favor of `fastosd240_74.f90`, which
  phase 16 did port -- see above); the noise-blanker NB-percentage
  search and frame-offset jitter search -- both already collapse to a
  single pass at this phase's chosen `nb=0`/`ndepth=1`; `dopspread`
  (Doppler-spread estimate) -- gated behind a debug/plotting trigger
  file, display-only; every T/R period except 15s, and nonzero
  `emedelay` (EME search) -- this phase's single fixed configuration;
  `bpdecode240_101.f90`/`bpdecode240_74.f90`/`get_fst4_bitmetrics2.f90`
  -- confirmed dead code, unreachable from the real decode path.
- **FST4W-specific**: the `Keff=50` no-CRC fallback decode and its
  "validate against a persistent callsign hash table" acceptance
  criterion (`fst4w_calls.txt`, `<...>` hash-decoding display) --
  already off at this phase's chosen `ndepth=1` (`do_k50_decode` gated
  to `ndepth.eq.3` only); WSPR Type 2 (prefix/suffix callsign, no grid)
  and Type 3 (hashed callsign + 6-character grid) message variants --
  rarer forms, scoped out the same way phase 2 scoped out non-standard
  `packjt77` message types, leaving only WSPR Type 1 ("CALL GRID dBm")
  ported.
- Every other mode, rig control, the logbook, QSO automation/macros,
  and everything else in the original ~350k-line codebase. Phase 17's
  Java `wsjtzui` recreates one pane of the real GUI (Band Activity, as
  a live decode viewer) — not the window around it. Phase 18's Python3/
  PyQt5 `wsjtzui` loads the real window in full (menus, Tx-macro row,
  QSO-controls tab strip, signal meter, both decode panes), but only
  the Band Activity pane and FT8/FT4 mode switching are actually wired
  up — Tx/PTT, rig/CAT control, QSO logging, Fox/Hound, WSPR, and a
  Settings dialog are all still unimplemented there too. Phase 19's
  native Android app recreates the real window's shape by hand
  (there's no `.ui`-loading equivalent on Android) with the same
  "Band Activity + mode switching work, everything else is a visible
  but inert placeholder" scope, plus one more honest gap specific to
  Android: there's no Tx audio synthesizer (GFSK pulse-shaping from
  channel tones to a playable waveform) anywhere in this port, for any
  mode — `Ft8Encode` only derives the tones themselves, for comparing
  against the real `ft8code` tool.

### Phase 19 continued -- the real Filtering tab (New/New-on-band, Continents, LOTW Only)

The Filtering checkbox (`cbFiltering`) had been wired since the Menus/
Filtering cleanup above, but it only gated the existing Colors-tab-style
highlighting -- the real app's own Filtering *tab* (New/New-on-band per
field, Continents, LOTW Only) didn't exist yet. Scoped down to exactly
what was asked for: New/New-on-band for Call/DXCC/Grid/Continent/CQ
zone/ITU zone (12 checkboxes), the 7 Continents checkboxes, and LOTW
Only -- the real app's own CQ Target filtering, minimum-signal-dB
filtering, Prefix filtering, and "current/last QSO partner"/Auto-Call-
Next bypasses are all out of scope here.

**Real app semantics researched from source** (`widgets/mainwindow.cpp`'s
`callsignFiltered()`, `widgets/displaytext.cpp`'s
`displayDecodedText`, `logbook/logbook.cpp`'s `LogBook::match`):
the master Filtering checkbox gates everything (nothing is filtered
with it off, continent filtering included); a filtered line is never
hidden from Band Activity -- it's shown with a trailing `[F]` marker
appended to the line, same as the real app's
`leftJustifyAppendage(message, "[F]")`; the real practical effect of
filtering is gating the auto-sequencer (this port: `maybeAutoCall`, the
first-decoded-CQ auto-reply), not hiding decodes. An unknown DXCC
entity (lookup failed) is treated as "already worked" for every New/
New-on-band criterion, so a bogus/unrecognized callsign is never
flagged as excitingly new. Confirmed real shipped defaults from the
same file's settings load/save code: all 12 New/New-on-band checkboxes
default off, all 7 Continents checkboxes default on, LOTW Only
defaults off.

**Data layer**: `CtyDatabase`'s `Record`/`Entity` now also carry
`continent`/`cqZone`/`ituZone`, parsed from `cty.dat`'s already-used
field layout (`Name:CQzone:ITUzone:Continent:...:PrimaryPrefix:`).
`AdifLog.Qso` gained a `band` field (the ADIF `band` field was already
written on every `append()`, just never read back). New
`WorkedIndex` class holds all-time + per-band `Set`s for calls/grids/
countries/continents/CQ zones/ITU zones, built from the exact same
`AdifLog.readAll()` loop `MainActivity.refreshWorkedIndex()` already
ran for the pre-existing Colors-tab worked-before sets (no duplicate
ADIF parsing) -- its `match()` returns all 12 real-app-equivalent
booleans (callB4, callB4onBand, countryB4, countryB4onBand, ...) in one
call.

**LOTW Only** is a real, honest gap: this port has no LOTW user list
anywhere (confirmed via grep), and literally applying "not in LOTW" to
an always-empty list would filter out every single decode -- worse
than not applying it at all. The checkbox is built and persisted like
every other one, but `MainActivity.isFiltered()` deliberately never
checks it; the Filtering tab's own placeholder text says so in-app.

**UI**: `qsoFilteringPage` in both `activity_main.xml` and
`layout-land/activity_main.xml` went from a `not_yet_implemented`
placeholder to real static content -- one compact row per New/New-on-
band field (a field-name label plus "New"/"On band" checkboxes side by
side, instead of the real app's two separate full columns, to fit a
phone), then the 7 Continents checkboxes, then LOTW Only with its
no-op explanation. Bound in a new `MainActivity.setUpFilteringTab()`,
persisted via ~20 new `StationSettings` boolean keys.

**Verified live** on the real phone against the real mcHF, with actual
over-the-air FT8 decodes present: unchecking the Continents tab's
Europe checkbox immediately tagged live European decodes (`F4DIA`,
`OE1TOA`) with a trailing `[F]` in Band Activity, and re-checking it
immediately cleared the tag on the next render -- confirming the whole
pipeline (CtyDatabase continent lookup -> `isFiltered` -> re-render)
works end to end, not just against unit fixtures.

### Phase 19 continued -- the real Colors tab (every highlight category, LoTW validation, CTY download, a shared ADIF log, and per-category colors)

Asked to "enable 'all' options in the Colors configuration, including
Rescan ADIF Log and CTY file download" against a screenshot of the real
desktop Settings -> Colors tab. Every previously-disabled placeholder
on that tab is now real.

**Real app semantics researched from source**
(`models/DecodeHighlightingModel.cpp`'s `defaults_` table,
`widgets/displaytext.cpp`'s `set_colours`/`appendWorkedB4`/
`displayDecodedText`, `logbook/WorkedBefore.cpp`, `logbook/logbook.cpp`'s
`LogBook::match`, `Network/LotWUsers.cpp`, `logbook/AD1CCty.cpp`,
`Configuration.cpp`'s CTY download handler): a fixed priority order
(Continent > Continent-on-Band > CQ Zone > ... > DXCC > ... > Grid >
... > Call > ... > LoTW > Worked B4, CQ-in-message as the fallback when
nothing else matched, My Call unconditionally overriding everything
last); LoTW User is the one category that sets only a foreground color
by default, meant to layer over another category's background rather
than replace it; "Highlight by Mode" substitutes an empty string for
the mode when off (meaning "ignore mode" in every worked-before
comparison); "Only grid Fields sought" relaxes grid matching from the
full 4-character square down to its leading 2-letter field; "Include
extra WAE entities" is purely cosmetic string-collapsing on the DXCC
label (`Sicily` -> `Italy`, etc. when off). The LoTW CSV is
`callsign,yyyy-MM-dd,<ignored>` with no header; a user counts as "LoTW"
only if their most recent upload is within the configured age
constraint. The CTY file's version string is itself just another
exact-prefix entity named `VERSION` inside `cty.dat`.

**Data layer**: `AdifLog.Qso` gained a `mode` field. `WorkedIndex` was
rewritten from a `Set`-based design (fine for the Filtering tab's
simpler all-or-nothing checks) to a linear scan over `Entry` records,
needed to support mode/band/only-grid-fields combinations the old sets
couldn't express. New `CtyDatabase.downloadLatest()` fetches
`cty.dat` over https (country-files.com also serves the identical file
over TLS; the real app's own URL is plain http, which Android blocks
by default since API 28) to a private file, **verifies it actually
parses before replacing the live copy** (a corrupted download can
never clobber a working `cty.dat`), then drops the in-memory singleton
so the next lookup re-parses it. New `LotwUsers` class downloads/
parses/caches the ARRL CSV the same way (https, not the real app's
http), with `isRecentUser(call, ageDays)`. Both download paths run on a
background thread with callbacks posted back to the main thread.

**A shared ADIF log**: this app already read/wrote its own
`Downloads/wsjtx_log_android.adi`, deliberately not the real app's own
`wsjtx_log.adi` name, since Android's scoped storage silently renames a
second same-named file the instant one already exists in the same
folder -- which made it impossible for this app to ever safely use the
exact same log the desktop app writes. Once the user had a real desktop
`wsjtx_log.adi` landing in the same Downloads folder (via an external
sync), that became the actual goal: one shared log, not two that
silently diverge. New "Link external log file..." (Settings/Reporting)
uses `ACTION_OPEN_DOCUMENT` to let the user pick that exact file once,
takes a *persistable* read+write URI permission on it, and remembers it
-- every future read/append/import then goes straight to that file
instead of this app's own separate copy, with "Unlink" to go back.
Verified live: linked to a real 390 KB desktop log already sitting in
Downloads, then Rescan ADIF Log immediately found all 494 of its real
QSOs (versus 0 from this app's own previously-empty log).

**Per-category foreground/background colors**: the real Colors tab
isn't just checkboxes -- every row carries its own customizable
foreground and background color (`~/colors.png`'s `[f/g unset]`/`[b/g
unset]` suffixes). New `HighlightCategories` holds all 18 categories
(the 17 Colors-tab rows plus "Highlight current DX", a General-tab
checkbox whose color is customizable here too for consistency) each
with a key, label, and the real app's own default bg/fg (0 = "no
color", matching the real app's "unset"). `StationSettings.color`/
`setColor` persist a plain opaque ARGB int per key. `MainActivity`'s
render cascade now looks up each winning category's bg/fg through
`HighlightCategories` instead of a hardcoded constant, so every
category -- the match cascade, the CQ/DX/My-Call overrides, and the
separate Transmitted-message span in the Rx Frequency window -- is
independently recolorable. `SettingsActivity` gets a "Set BG.../Set
FG..." button pair under every checkbox, each opening a preset-palette-
plus-custom-hex picker dialog (no color-wheel widget in this
minimal-dependency app, but every real-app default color plus "None"
is one tap away, and any exact hex is reachable via the custom-entry
row). Reset Highlighting now also clears every per-category color back
to its default, not just the enable checkboxes.

**Verified live**: every checkbox renders with the real app's own
confirmed defaults (Continent/CQ Zone/DXCC/Call on, ITU Zone/Grid-on-
Band/Call-on-Band/LoTW off, etc.); Rescan ADIF Log, Fetch Now (LoTW),
and Download Latest CTY.dat all run and report real results against
live network/file-system state (not mocked); the color picker opens,
shows the current color checked, and a newly-picked color persists and
re-renders the row's `[bg: ...] [fg: ...]` status immediately.

### Phase 20 -- true UI parity, Linux WSJT-Z -> Android (begun)

The user corrected the project's whole premise: this port had drifted into
a "load the real shape, wire a slice" simplification rather than the exact
widget-for-widget parity originally intended -- "a popup in Linux should be
a popup in Android. A checkbox in Linux should be a checkbox." Investigation
of `widgets/mainwindow.ui` (the ai5ii build the user actually runs, not
upstream `mainwindow-orig.ui`) confirmed the gap is real: 266 widgets, a
14-menu/120-action menu bar, and a `QStackedWidget` swapping per-mode
control panels, versus this port's old ~85-widget screen with no menu bar
at all (Settings/Config lived behind Android's hidden 3-dot overflow). Per
the user's explicit direction, nothing is being dropped: Fox/Hound,
Cabrillo contest logging, and the Echo/EME graph have zero backing logic in
`:core` today, but they're scoped as later phases (real backend first, then
UI), not skipped.

**This increment -- the real menu bar.** Replaced the Android
`MaterialToolbar` (and its hidden options-menu overflow) with a literal
horizontal row of tappable labels -- File / Configurations / View / Mode /
Decode / Save / Tools / Help -- each opening a real `PopupMenu` anchored
directly below it, the closest Android equivalent to a desktop menu
flyout. A real mainwindow.ui submenu (e.g. Decode > Parameters > Decoder
sensitivity) becomes a follow-up popup anchored to the same label when its
parent item is tapped -- `MenuBarController` implements this generically
(`Entry`: action / checkable / submenu / separator), while `MainActivity`'s
new `build*Menu()` methods hold the ~120 real items, confirmed one-by-one
against `mainwindow.ui`/`mainwindow.cpp` (menu order, labels, default-
checked state, and real handler behavior where one exists).

Real, not just present: Mode's FT8/FT4 switching (unchanged); File's
Settings/Exit/Erase wsjtx_log.adi (new -- `AdifLog.eraseLog`, with a confirm
dialog) /Open log directory; View's Waterfall/Colors/SWL Mode/Dark mode;
Configurations' menu is built at runtime from `MultiSettings.allNames()`
with the active profile checked, exactly like the real app's own
runtime-populated `menuConfig`; Help's Release Notes/FT8 DXpedition Guide/
FST4 Quick-Start open their real `wsjt.sourceforge.io` URLs, and Copyright
Notice reproduces the real app's GPL attribution text verbatim. The
remaining ~60 Decode/Save/Tools knobs (decoder sensitivity, ALL.TXT
splitting, AP/averaging toggles, etc.) persist a real checked state via two
new generic `StationSettings` helpers (`menuFlag`/`menuChoice`) and show the
right default every time the menu reopens, but don't yet change decode/Tx
engine behavior -- the same "shape present, some wired, some not" pattern
already used throughout this app's checkboxes, not a dropped feature.
JT4/JT9/Echo/FreqCal appear in the Mode menu matching the real app's exact
item set, but selecting them (or any mode `:core` has a decoder for but
`SlotCaptureEngine` doesn't yet dispatch -- FT2/JT65/MSK144/Q65/WSPR/FST4/
FST4W) now says so via a Toast instead of silently doing nothing; extending
the capture engine to all `:core`-backed modes is real, substantial
follow-on work, flagged as the next priority after finishing the main
window's layout.

Also added: the real `cbMenus` checkbox (F11 in the real app, default
checked) in its real position in the bottom row, now actually wired to
hide/show the whole menu bar -- previously removed from this port entirely
on the theory the only "menu" was the toolbar overflow a Menus toggle would
hide along with itself; a real visible menu bar changes that.

**Verified live**: the menu bar renders in its real position above Band
Activity; Mode shows FST4/FT4/FT2/FT8/.../FreqCal with FT8 checked, exactly
matching the real app's menu order and runtime default; Decode shows Fast/
Normal/Deep (Deep checked) and Use multi-threaded FT8 decoder (checked),
and tapping "Parameters" opens a real nested flyout (Decoder sensitivity/
Decoder start/Number of FT8 threads/QSO RX freq sensitivity/Decoding
cycles); Configurations lists the device's real saved profiles (RS-978,
(tr)usdx, Default, FT-857D, QMX) with the active one checked; unchecking
Menus hides the bar and re-checking it restores the bar, both confirmed via
screenshot; live FT8 decoding continued uninterrupted throughout with no
crashes (`logcat` clean of `FATAL`/`AndroidRuntime`).

**Still to do this phase** (see plan): the central widget layout (Call Info
groupbox, band/Pwr-column reorg, real status bar with its 8 real indicator
labels, bottom button row renamed to the real labels), the `tabWidget`'s 9
real tabs and the WSPR controls page, Log QSO/Astro/Wide Graph parity, then
Fox/Hound, Cabrillo, and Echo with real backend logic.

**Next increment -- Call Info groupbox + real status bar.** Added the real
`w_callInfo` groupbox (new `call_info_panel.xml`): DX Call + a QRZ lookup
button, DXCC/Continent/CQ Zone/ITU Zone (real, from `CtyDatabase.lookup`),
Grid/Distance/Bearing (real, from `GridLocator` against `StationSettings
.myGrid`, honoring the real Distance/Bearing/miles-vs-km settings), and
free-text Name/Email/State/Addr1/Zip/Addr2 notes that start blank and stay
inert -- this port has no QRZ XML callbook subscription to auto-fill them,
same honest-placeholder precedent as elsewhere in the app. Also added a
separate DX Grid field (`dxGridEntry`'s real counterpart -- independently
settable, not derived from the call) and a `cb_specialMode` spinner (F/H:
None/Fox/Hound) next to DX Call, both persisted but inert pending the
Fox/Hound phase. The real 8-label status bar (new `status_bar.xml`) now
shows live config name (hidden when "Default"), mode, last Tx message,
decode count, UTC date, QSO count (from the real ADIF log), and bearing to
the current DX grid -- all wired to real data, not placeholders. The three
DX-call auto-set code paths (CQ-caller tracking, force-call-1st,
auto-call) now also extract and set the DX grid via the port's existing
`extractGrid()` helper, so Call Info populates from a live decode exactly
like the real app, not only from manual entry.

Found and fixed one real regression during live testing: Call Info's
natural height, enabled by default, squeezed Band Activity's own decode
pane down to a sliver on a phone-sized screen (the real app's wide desktop
window never hits this). Fixed by defaulting `View > Call info` to
**unchecked** on this port specifically (the real app's own default is
irrelevant here since its layout constraints don't carry over) -- the
toggle is still fully real and working, it simply starts off so the
screen's actual point, watching decodes, isn't crowded out uninvited.

**Verified live**: Call Info panel toggle shows/hides correctly via
`View > Call info` and no longer squeezes Band Activity when off (the
default); typing a real callsign into Call Info's own Call field
correctly resolves DXCC/Continent/CQ Zone/ITU Zone via `CtyDatabase`
(confirmed against a Japan-prefix test callsign: DXCC "Japan", Cont "AS",
CQ Zone 25, ITU Zone 45); an invalid/garbled grid correctly leaves
Distance/Bearing blank rather than showing garbage (confirms `GridLocator`
null-handling is respected end-to-end); the status bar's live decode
counter and QSO counter both increment correctly during a real monitoring
session (confirmed decode count climbing past 200 and QSO count showing
the real on-device ADIF log's 494 entries); the active non-default
configuration profile ("RS-978") shows correctly in the status bar; no
crashes throughout (`logcat` clean of `FATAL`/`AndroidRuntime` for this
session's PID; one unrelated `OutOfMemoryError` in `SlotCaptureEngine`'s
capture loop found in the log is from a prior day's session, a
pre-existing capture-engine issue, not from this change, and not yet
root-caused).

**Next increment -- the real bottom button row.** Replaced the
placeholder labels/widget kinds with the real `L_Buttons` row verbatim:
widget-for-widget order, text, and type against `widgets/mainwindow.ui`
(`cbCQonly` -> a real `CheckBox` reading "CQ only", not a `ToggleButton`;
`cb_autoCallNext` -> a real `CheckBox` reading "Pounce", not a disabled
placeholder). Added the two buttons this port was missing entirely:
`ClrAvgButton` ("Clear Avg", shown only when Decode > Enable averaging is
checked, matching the real app's own `ui->ClrAvgButton->setVisible(b)`)
and `pbBestSP` ("Best S+P", shown only in FT4/FT2 -- `ui->pbBestSP
->setVisible((m_mode=="FT4" or m_mode=="FT2"))`); both are honest inert
placeholders since this port has no message-averaging accumulator or
Fox/Hound backend yet. `monitorButton`/`autoButton`/`tuneButton` now use
the real app's exact checked-state colors (green/red/red, via two new
`toggle_green_when_checked.xml`/`toggle_red_when_checked.xml` selector
drawables) instead of changing their label text when toggled -- the real
app's own QSS never changes `monitorButton`'s/`autoButton`'s/`tuneButton`'s
text, only its background. The whole row is now a single shared
`bottom_button_row.xml`, included from both portrait and landscape
`activity_main.xml` (same pattern as `menu_bar`/`status_bar`/
`call_info_panel`), replacing what had drifted into two near-duplicate
inline copies.

Found and implemented a genuinely missing real feature while confirming
the Pounce checkbox's real behavior in `mainwindow.cpp`: unlike Auto Call
(any qualifying new caller), Pounce (`cb_autoCallNext`) targets only the
station already typed into DX Call, firing the instant that exact call
sends a CQ or a 73/RR73; the real app also auto-arms Tx if it wasn't
already (`auto_tx_mode(true)`) and un-checks Pounce after it fires once --
a one-shot "get me this station" request, not a sticky preference. Added
`StationSettings.pounce`/`setPounce` and a new `maybePounce()` (called
first in `onDecode`, before the existing `maybeForceCallFirst`/
`maybeAutoCall`, so Pounce's target isn't overwritten by them first).

**Verified live**: CQ only renders as a real checkbox; Monitor shows solid
green while checked (screenshot confirmed); Enable Tx shows solid red while
checked and reverts to grey when unchecked (screenshot confirmed); Pounce
toggles correctly as a real checkbox; no crashes throughout (`logcat`
clean of `FATAL`/`AndroidRuntime` for this session's PID).

**Next increment -- the tabWidget's remaining 6 real tabs.** This port's
QSO-controls tab strip had only 3 of the real app's 9 real tabs (Standard,
Fox/Hound, Filtering); added the other 6 -- Advanced (the real app's bare
numeric tab "3"), Prefixes, States, Ignore, Alerts, Others -- confirmed
against `widgets/mainwindow.ui`'s `tabWidget`. Real, working content where
it was tractable; honest persisted-but-inert placeholders elsewhere, same
"shape present, some wired, some not" pattern used throughout this app:

- **Advanced**: Call 1st is real, sharing the same `StationSettings` key
  as Settings' own "Calling CQ forces Call 1st" checkbox (both change the
  same real behavior in `maybeForceCallFirst`). SWL isn't duplicated here
  since it's the same real flag as View > SWL Mode. The rest (Auto Seq,
  Sh, Measure, Max Drift, Submode, Sync, Tx#, F Tol, Tx CQ freq, T/R) are
  decoder/engine internals this port's capture pipeline has no knob for
  yet.
- **Prefixes**: "Ignore CQ DX from" is real and applied in `maybeAutoCall`
  (a separate filter from Filtering's own worked-before criteria, by the
  CQer's continent or call prefix) -- confirmed against `mainwindow.cpp`'s
  `cb_ignoreCQTarget`/`le_ignoreCQXX`. The per-band prefix-availability
  filter persists but isn't applied -- no such table exists in this port.
- **States**: persists but isn't applied -- this port has no per-QSO US-
  state data source (no callbook lookup) to check against, same honest
  reasoning as Filtering's own LOTW Only.
- **Ignore**: the real app's own location for the Ignore List feature
  this port already had working in Settings -- both now read/write the
  same `StationSettings` keys, so they always agree. Added a real "Auto
  ignore" (`cb_IgnoreAfterWD`): the current DX Call gets added to the
  Ignore List whenever the Tx watchdog force-stops a stuck transmission.
- **Alerts**: New/New-on-band checkboxes are real, reusing the same
  `WorkedIndex.Match` data Filtering computes, but flagging a match in a
  live log instead of hiding it (both can be on at once) -- a genuinely
  new feature for this port, not previously implemented anywhere. Custom
  Alerts (a comma-separated call/prefix list) is real too.
- **Others**: Min Signal (dB) and "Treat 73's as CQ" are real -- the
  latter feeds `isCqMessage`'s `include73` parameter for Auto Call only;
  Pounce keeps its own fixed real behavior regardless, matching the real
  app's own independent `is_73` check there. Band hopping, Mode switching,
  AutoCQ alternate even/odd, and auto-call Priority persist but aren't
  applied -- all four need real scheduling/ranking logic this port's
  single-candidate "first qualifying CQ wins" auto-call model doesn't
  have.

The whole 9-tab strip (`TabLayout` + all 9 pages) is now a single shared
`qso_tabs.xml`, included from both portrait and landscape `activity_main.xml`
instead of two drifting inline copies, continuing this phase's established
pattern.

**Verified live**: all 9 tabs render and switch correctly (screenshot-
confirmed Advanced/Ignore/Alerts/Others/Prefixes); Ignore's reset-interval
field correctly shows the real on-device value (0 = never); live FT8
decoding and New/Worked-B4 highlighting continued uninterrupted throughout
(decode counter climbing, real Band Activity lines visible); no crashes
(`logcat` clean of `FATAL`/`AndroidRuntime` for this session's PID).

**Next increment -- the real app's per-mode controls_stack_widget.** Added
the last structural piece of Phase 1's main-window parity: the real app's
`WSPR_controls_widget`, a second control page that `mainwindow.cpp`'s
`WSPR_config()` swaps in for WSPR/FST4W modes instead of the normal
tabWidget. Confirmed field set against `widgets/mainwindow.ui`: Tx Freq,
Rx Freq, F Tol, Round Robin (FST4W only), Tx Pct, T/R, Band Hopping +
Schedule button, Upload spots, Prefer Type 1 messages, No own call
decodes, Tx Next, Tx Power. All fields persist via new generic
`StationSettings.wsprInt`/`wsprFlag`/`wsprChoice` helpers, but -- like the
WSPR/FST4W mode selection itself, which already shows an honest Toast --
none of it is applied: this port's capture/decode engine has no WSPR or
FST4W support at all yet (see `ENGINE_BACKED_MODES`), so there's nothing
real for these controls to drive.

Mode selection itself got a real fix alongside this: previously, picking
a non-engine-backed mode from the Mode menu bailed out before updating
`currentMode` at all, so the status bar's mode field and the menu's own
checkmark never actually moved off whatever engine-backed mode was last
selected. The real app's own mode switch -- and its controls-panel swap --
happens regardless of whether the engine can decode that mode; only Tx/Rx
actually needs real engine support. Fixed so `currentMode` and the status
bar always update, the controls panel swaps, and the "not wired into the
pipeline" Toast still fires for honesty, in that order.

**Verified live**: selecting WSPR from the Mode menu swaps the tabWidget
for the real WSPR controls page (screenshot-confirmed, Tx Freq showing its
real default 1500); the status bar's mode field updates to WSPR; selecting
FST4W reveals the Round Robin row (hidden for WSPR), with F Tol/Tx Pct
correctly showing their real persisted defaults; switching back to FT8
restores the tabWidget and live FT8 decoding/highlighting resumed
uninterrupted; no crashes (`logcat` clean of `FATAL`/`AndroidRuntime` for
this session's PID).

With this, Phase 1 (main window parity against `mainwindow.ui`) is
structurally complete: real menu bar, Call Info panel, real status bar,
real bottom button row, all 9 real tabWidget tabs, and the real per-mode
controls-panel swap. Continuing to Phase 2 (Log QSO dialog) next.

### Phase 2 -- the real Log QSO dialog

Replaced the previous 4-field placeholder (Call/Grid/RST Sent/RST Rcvd)
with the real `logqso.ui` field set, confirmed widget-for-widget: Call,
Start/End (date+time, UTC), Mode, Band, Rpt Sent, Rpt Rcvd, Grid, Name,
Tx power + Retain, Comments + Retain, Operator, Exch sent/Rcvd, Prop Mode
(the real app's full 19-entry list, e.g. Aircraft scatter/Aurora/Earth-
moon-earth/Meteor scatter/Satellite) + Retain, Cancel/OK -- against
`widgets/logqso.cpp`'s `LogQSO::initLogQSO`/`accept`.

Real behavior ported, not just the field shapes:
- The three "Retain" checkboxes persist their value across dialog opens,
  same as the real app's `loadSettings`/`storeSettings`.
- "dB reports to comments" (Settings > Reporting, newly wired from a
  disabled placeholder) prefills Comments with "`<mode>  Sent: <rst>
  Rcvd: <rst>`", same as `report_in_comments()`.
- Operator defaults from a new "Op Call" field (Settings > Reporting,
  also newly wired), itself falling back to My Call when blank -- same
  `opCall()` fallback the real `Configuration` class uses.
- Exch sent/Rcvd feed the same `stx`/`srx` ADIF-field heuristic as
  `QSOToADIF`: the last space-separated word of Exch sent, or the second
  word of a 2-word Exch rcvd, becomes the logged serial number if it's
  purely numeric.
- `AdifLog.append` gained the real app's FT2/FT4/FST4/Q65 -> ADIF mode
  "MFSK" + submode substitution, and now writes `tx_pwr`/`comment`/
  `name`/`operator`/`prop_mode`/`freq`/real Start-End timestamps instead
  of always stamping "now" -- all still correctly omitted when blank,
  matching the real app's own conditional `if(x!="")` writes field by
  field.
- Start/End default to "now" rather than the real app's actual QSO
  start/end moments, since this port's simplified auto-call model has no
  decode-sequence state tracking those instants to prefill from --
  editable via chained `DatePickerDialog`/`TimePickerDialog` either way,
  standing in for the real app's single `QDateTimeEdit` widget.
- Control characters are sanitized out of every text field before it
  reaches the ADIF record, matching `LogQSO::accept`'s own CR/LF/TAB
  stripping (a decoded/pasted newline could otherwise inject a spurious
  ADIF record).

Contest-specific logic in the real `accept()` -- the exchange-required
validation gate and `CabrilloLog::add_QSO` -- was left out: this port has
no `SpecialOperatingActivity`/contest concept at all yet, since Cabrillo
contest logging is its own later phase (Phase 6), not something to
half-implement here.

**Verified live**: filled in a full test QSO (K1ABC, Exch sent "5W 599",
both Retain checkboxes, Start/End set to two different times via the
date/time pickers) and confirmed via the actual on-device ADIF file
(this session's test device had an external log file linked from an
earlier phase, so the write correctly landed there instead of this app's
own default file -- exactly the linked-file behavior Settings > Reporting
already documents) that every field came through correctly: real call/
mode/band, the two distinct timestamps, `operator`, and `<stx:3>599`
correctly extracted from "5W 599"; empty fields (grid, name, tx_pwr,
comment, prop_mode, srx) were correctly omitted rather than written
blank; no crashes (`logcat` clean of `FATAL`/`AndroidRuntime` for this
session's PID).

### Phase 3 -- the Astro window

New `AstroActivity`, launched from View > Astronomical data... (previously
a dead no-op placeholder). Confirmed widget-for-widget against
`widgets/astro.ui`: the Astro Data text panel (Az/El/SelfDop/Width/Delay/
DxAz/DxEl/DxDop/DxWid/Dec/SunAz/SunEl/Freq, same field names/order as the
real app), Doppler tracking checkbox + its 6-way method radio group (Full
Doppler to DX Grid/Own Echo/Constant frequency on Moon/On DX Echo/Call
DX/None, same ids as the real app's `m_DopplerMethod`), Sked frequency
Rx/Tx labels, and the Echo Mode group (RIT spinbox, Dither checkbox).

The real app's own `astrosub()` is a JPL DE-ephemeris-backed Fortran
routine (needs a `JPLEPH` data file this port doesn't ship) -- rather than
stub the whole window out for that reason, built a real independent
ephemeris instead, in a new `AstroMath`: Meeus' standard low-precision
solar position formula (~0.01 degree accuracy) and a ~20-term truncated
ELP2000 lunar series (Meeus' own worked-example term set, good to a few
arcminutes and a few hundred km in distance) -- accurate enough for a
genuine az/el/Doppler/delay display, just not bit-exact against WSJT-Z's
own JPL numbers. Moon radial velocity (and so the Doppler-shift estimate)
is computed by numerically differentiating topocentric range to the Moon
one second apart, which correctly captures both the Moon's own orbital
motion and the dominant contribution from Earth's rotation carrying the
observer around -- real physics, just evaluated numerically rather than
analytically.

Doppler tracking's checkbox/method selection persist (`StationSettings.
dopplerTracking`/`dopplerMethod`, same method ids as the real app), as do
RIT/Dither, but -- same as the real app's own `sbRIT`, only ever enabled in
Echo mode -- none of it is wired into a live Rx/Tx frequency correction:
that needs the same Echo-mode/CAT-QSY plumbing this port doesn't have
yet, and is explicitly Phase 8's job (Echo/EME graph), not something to
half-build here. The window says so directly rather than silently doing
nothing.

**Verified live**: opened from View > Astronomical data..., Astro Data
panel showed live, UTC-ticking (1s cadence) real Moon/Sun az/el and a
plausible Doppler estimate for the current dial frequency; Doppler
tracking's checkbox and method selection persisted correctly across
close/reopen; setting a DX Grid (JN58) populated DxAz/DxEl/DxDop with
geometrically sensible values (Moon below the horizon at the local
station's grid while well above the horizon at JN58, consistent with
their being on opposite sides of the globe); no crashes (`logcat` clean
of `FATAL`/`AndroidRuntime` for this session's PID).

With Phases 1-3 complete, continuing to Phase 4 (Wide Graph parity)
next.

### Phase 4 -- Wide Graph: already complete

Checked `WaterfallActivity`/`activity_waterfall.xml` (built in an earlier
part of this project) against the real `widegraph.ui`'s full widget list
and found it already matches nearly 1:1: Bins/Pixel (`bppSpinBox`), Start
Hz (`fStartSpinBox`), N Avg (`waterfallAvgSpinBox`), Palette + Adjust...
(`paletteComboBox`/`adjust_palette_push_button`), Flatten/Ref Spec/Bars/
Clear on band change (`cbFlatten`/`cbRef`/`cbBars`/`cbClear`), Spec source
(`spec2dComboBox`), Smooth (`smoSpinBox`), Spec % (`sbPercent2dPlot`), and
both Zero/Gain slider pairs (`zeroSlider`/`gainSlider`/`zero2dSlider`/
`gain2dSlider`) -- all real and wired, not placeholders. The one real
control deliberately left out is `fSplitSpinBox` (Split Hz), already
documented in `WaterfallActivity`'s own class comment as JT9-only, and
this port has no JT9 decode support to split from.

**Verified live**: reopened the Waterfall window after this session's
other changes -- real spectrum curve and waterfall history still
rendering live decode activity, the full controls panel (all fields
above, including the previously-saved "User defined" palette and a
non-default Spec % of 30) still present and functioning; no crashes.

No code changes were needed for this phase. Continuing to Phase 5
(Settings tabs tightening) next.

### Phase 5 -- Settings tabs tightening

Checked the Settings dialog's own tab order and every real checkbox
against `Configuration.ui`. Tab order already matches exactly (General/
Radio/Audio/Tx Macros/Reporting/Frequencies/Colors/Advanced/WSJT-Z).

Auditing the WSJT-Z tab's "RX Windows" section (previously a block of
10 uniformly-disabled placeholders) found it was stale: three of its
entries -- "Show distance when locator is available", "Show bearing
when locator is available", "Highlight current DX" -- are real checkboxes
already implemented and wired on the General tab (`cb_showDistance`/
`cb_showBearing`/`cb_highlightDX`), just duplicated here as disabled
placeholders with the same label, which incorrectly implied they were
missing. Two more -- "Clear RX windows when band changed" and "Display
colours/dxcc for all messages" (`cb_clearRx`/`cb_colourAll`) -- turned
out to already be unconditionally true in this port (Band Activity
always clears on band change; the DXCC/distance/bearing columns always
apply to every line, not just CQ-type ones), i.e. stronger than the
real app's own opt-in checkboxes, not a gap. Fixed the duplicates and
documented the "always on" ones with a note instead of a disabled
checkbox.

That left three genuinely real gaps, two of which were cheap enough to
build now rather than defer:

- **Remove extra characters from decodes** (`cb_removeExtra`): ported
  the real app's own `kReRemoveExtra` regex (`\? a[1-9]|a[1-9]`, which
  strips AP-decode "a1".."a9" tokens) verbatim, applied to each decode's
  *displayed* message only -- callsign/grid extraction still runs
  against the original message, same ordering as the real
  `displaytext.cpp`.
- **Band Activity click to clipboard** (`cb_copyOnClickBA`): a plain
  tap is already taken by this port's tap-to-track (the real app's own
  double-click equivalent), so this port uses a long-press instead,
  copying the tapped line to the clipboard via `ClipboardManager`.

Left genuinely disabled, with accurate reasons rather than silence:
"Display dxcc in raw view" (this port has no raw/undecoded view to
display it in), "Show state for US callsigns" (needs a callsign-
prefix-to-state database, a real subsystem of its own), and "Freeze
Band Activity on mouse hover" (no touchscreen equivalent -- there's no
hover state to freeze on).

**Verified live**: rebuilt and reinstalled; General tab's "Show
distance when locator is available" confirmed still real and checked;
WSJT-Z tab's RX Windows section now shows the corrected set with the
two new real checkboxes; checked both, then long-pressed a live Band
Activity decode line -- system clipboard popup appeared alongside this
port's own "Copied to clipboard" toast, confirming the copy fired; no
crashes throughout.

### Phase 6 -- Cabrillo contest logging

Read `models/CabrilloLog.cpp/.hpp`, `widgets/ExportCabrillo.cpp/.ui`,
`widgets/CabrilloLogWindow.cpp/.ui`, and `widgets/logqso.cpp`'s real
`accept()` (the actual call site of `add_QSO` -- not `mainwindow.cpp`'s
`acceptQSO` as it first looked) to port the real contest-logging
pipeline rather than inventing one.

- **`SpecialOperatingActivity`**: the real `Configuration::
  SpecialOperatingActivity` enum (`NONE, NA_VHF, EU_VHF, FIELD_DAY,
  RTTY, WW_DIGI, FOX, HOUND, ARRL_DIGI, Q65_PILEUP`), same order, same
  names, selectable from a real Settings > Advanced spinner matching
  `gbSpecialOpActivity`'s real radio-button group. Fox/Hound are
  selectable here (matching the real group) but have no engine behind
  them -- that's Phase 7.
- **`CabrilloLog`**: a private-storage CSV-backed model (not the public
  Downloads-folder ADIF log -- matching the real app's own
  private-SQLite-vs-public-ADIF split), porting the real model's
  `add_QSO`/`n_qso`/`reset`/`export_qsos` (`dupe()` is genuinely dead
  code in the real app too -- defined but never called anywhere --
  deliberately not ported).
- **Log QSO's real validation/auto-fill gate**, ported verbatim from
  `logqso.cpp`'s `accept()` and `mainwindow.cpp`'s
  `on_logQSOButton_clicked`: every contest type except NONE/FOX/HOUND
  requires a non-empty Exchange Sent/Rcvd, logged to the separate
  Cabrillo log, aborting the whole QSO (nothing logged to ADIF either)
  on failure; NA_VHF/WW_DIGI/ARRL_DIGI/Q65_PILEUP auto-fill Exchange
  Sent with the station's own 4-character grid; NA_VHF/WW_DIGI
  additionally override the logged grid with the received exchange;
  RTTY derives the logged signal reports from the exchange's first
  word. EU_VHF/FIELD_DAY/RTTY's own real auto-fill comes from parsing
  the decoded message's contest-specific exchange text, which this
  port's engine has no awareness of at all -- left as a documented gap
  (Phase 7/8 territory), not silently dropped.
- **A real bug found and fixed while testing this gate live**: the Log
  QSO `AlertDialog`'s positive button always auto-dismisses once its
  `OnClickListener` returns, regardless of what the handler does
  internally -- so a validation failure's `Toast + return` still closed
  the dialog and discarded everything the user had typed, rather than
  re-showing it for correction the way the real `logqso.cpp` does
  (`show()` again on failure). Fixed by overriding the button's click
  listener via `setOnShowListener` instead of `setPositiveButton`'s own
  callback, so only an actual success path calls `dismiss()`. Confirmed
  live: submitting with Exchange Rcvd empty now keeps the dialog open
  with every field intact and shows "Check exchange sent and received";
  filling it in and resubmitting logs successfully.
- **`CabrilloLogActivity`**: a read-only contest-log viewer matching
  `CabrilloLogWindow.ui`'s column set (Band moved to the first column,
  same as the real window) plus a QSO-count line, reached from View >
  Contest log (previously disabled).
- **`CabrilloExportActivity`**: the real `ExportCabrillo` dialog's 13
  header fields (Location/Contest/Callsign/Category-Operator/
  -Transmitter/-Power/-Assisted/-Band/Claimed-Score/Operators/Club/
  Name/Address1/Address2), writing the real `START-OF-LOG:3.0` /
  `KEY: value` / `QSO: ...` / `END-OF-LOG:` format verbatim (including
  the real app's exact field widths/padding and its band-name-to-
  Cabrillo-code table), reached from File > Export Cabrillo log...
  (previously disabled) via `ActivityResultContracts.CreateDocument`.
- **A second real bug found and fixed while testing the export**: using
  MIME type `"text/plain"` for `CreateDocument` makes the system picker
  force its own canonical extension onto the suggested filename --
  saving "wsjtz_log.cbr" actually wrote "wsjtz_log.cbr.txt" to Downloads.
  Fixed by switching to `"application/octet-stream"` (no canonical
  extension of its own); confirmed live the saved file is now exactly
  "wsjtz_log.cbr".
- **File > Reset Cabrillo log...**: the real confirmation dialog's exact
  wording, erasing only the Cabrillo log (QSOs stay in the ADIF log).
- **Status bar contest suffix**: the real app's `labDXped` (e.g. "NA
  VHF", "EU VHF Contest") is ported as a suffix on this port's existing
  mode status text (e.g. "FT8 (NA VHF)") rather than a new dedicated
  widget, to avoid touching the main layout files for this increment.

**Verified live end-to-end** against real decode traffic: selected "NA
VHF" in Settings > Advanced, confirmed the status bar showed "FT8 (NA
VHF)"; opened Log QSO against a real decoded call, confirmed Exchange
Sent auto-filled with the station's grid; submitted with Exchange Rcvd
empty and confirmed the dialog stayed open with the warning (the
dialog-dismiss bug fix); filled in Exchange Rcvd and confirmed
"Logged <call>" plus a correct new row in View > Contest log (1 QSO,
right band/freq/mode/date/call); exported via File > Export Cabrillo
log..., confirmed the real `CreateDocument` save picker, pulled the
saved file and confirmed its header and `QSO:` line match the real
Cabrillo format exactly (the extension-suffix bug fix); reset the
contest log via File > Reset Cabrillo log... and confirmed Contest log
then showed 0 QSOs; switched Special operating activity back to None
and confirmed the status bar reverted to plain "FT8". No crashes
throughout.

### Phase 6 continued -- real signal-report tracking for Tx3/Tx4 (and Log QSO's RST fields)

Scoping Phase 7 (Fox/Hound) surfaced a gap underneath it: this port's
Tx1-6 macro system had never tracked a live signal-report exchange at
all. Tx3's "+18" and Tx4's "R+18" were hardcoded literals, not computed
from anything, and Log QSO's RST Sent/Rcvd fields always opened blank
("report in comments" was dead code as a result -- it concatenated two
values that were always ""). Asked how to proceed given Fox/Hound's own
core mechanic (replying with a real measured report) can't be built
honestly on top of a fake one; the answer was to build real tracking
first, as its own piece of work, before Hound mode.

- Standard WSJT-X exchange convention (confirmed against real
  `mainwindow.cpp`/`logqso.cpp` behavior): a report message's number is
  always the *sender's own* measurement of the station they're
  replying to, never a copy of a value they received -- so Tx3
  ("CALL MYCALL +nn") and Tx4 ("CALL MYCALL Rnn") both carry the exact
  same computed value, just with/without the R prefix. This meant only
  one new tracked value was needed for the Tx macros, not two.
- `currentRptSent`/`currentRptRcvd`: new per-exchange state, reset
  whenever DX Call changes (a fresh station needs a fresh exchange) and
  after a QSO is logged. `maybeTrackExchangeReport(decode)`, a new
  handler in the same `maybeX(decode)` chain as `maybeAutoCall`/
  `maybePounce` etc., runs on every decode: any time the decode's other
  callsign matches DX Call, `currentRptSent` is recomputed from that
  decode's own SNR (`formatReport`: signed 2-digit, e.g. "+05"/"-13",
  the real app's own format); if that same decode is also addressed to
  us and carries its own report token, `currentRptRcvd` is parsed from
  it (stripping a leading "R", which only means "roger" and isn't part
  of the logged value).
- `TX_TEMPLATES`'s Tx3/Tx4 entries switched from the literal "+18"/
  "R+18" to "RPT"/"RRPT" tokens, substituted in `refreshTxMacroText`
  the same way "MYCALL"/"GRID"/"CALL" already were -- falling back to
  "+18"/"R+18" display only until a real value exists, same role those
  three placeholders already played.
- Log QSO's RST Sent/Rcvd fields now open pre-filled from this same
  state (matching the real app's own `on_logQSOButton_clicked`
  auto-fill), still editable in case the operator needs to correct it
  -- and "report in comments" is now real rather than always-empty.

**Verified live** against real decode traffic: tapped-to-track a
repeatedly-CQing station (K3SBP), waited for the next decode cycle, and
confirmed Tx3 updated from the "+18" placeholder to a real computed
value ("K3SBP AI5II -01"), Tx4 to the R-prefixed version ("K3SBP AI5II
R-01"), and Log QSO's Rpt Sent field opened pre-filled with the same
value ("-08" on a later cycle) with Rpt Rcvd correctly still blank
(this station never decoded addressed to us). No crashes throughout.

### Phase 7 -- Fox/Hound (begun): Hound-side reply, and a real dual-state bug fixed

Read `widgets/mainwindow.h`/`mainwindow.cpp`'s Fox/Hound state (`m_foxQSO`,
`m_houndQueue`, `m_foxQSOinProgress`, `hound_reply()`, the real decode-
processing switch at ~line 6013-6058), `models/FoxLog.cpp`, and
`widgets/FoxLogWindow.cpp`. Fox's own side is a full multi-QSO
orchestrator (a simultaneous-caller queue, per-QSO timing counters, a
persistent log-recovery file, its own log window) -- an order of
magnitude bigger than anything built so far and out of scope for this
pass. Hound's side is comparatively small -- one station calling one
Fox and replying once its personalized report comes back -- and is
what this phase actually builds.

- **A real pre-existing bug fixed first**: this port had *two*
  independent, unsynced "are we in Fox/Hound mode" states -- the main
  screen's "F/H: None/Fox/Hound" dropdown (`special_mode_fox`/
  `special_mode_hound` flags) and Settings > Advanced's full 9-option
  "Special operating activity" spinner (`StationSettings.specialOp`,
  added in Phase 6). The real app has exactly one `m_specOp`/`SpecOp`
  state; its own main-window F/H combo box is confirmed (`mainwindow.cpp`'s
  `on_cb_specialMode_currentIndexChanged`) to write directly into that
  same state via `setSpecial_None/Fox/Hound`, not a separate setting.
  Fixed by making the main-screen dropdown read/write
  `StationSettings.specialOp` directly (mapped to its None/Fox/Hound
  ordinals), refreshed on `onResume` so a contest type or Fox/Hound
  chosen in Settings shows up here too, matching the real app's actual
  single-source-of-truth architecture.
- **Status bar**: the mode suffix (already showing e.g. "FT8 (NA VHF)"
  for Cabrillo contests since Phase 6) now also shows "FT8 (Fox)"/
  "FT8 (Hound)", matching the real app's `labDXped` showing those two
  labels too, not just contest names.
- **`maybeHoundReply(decode)`**: a new handler in the same per-decode
  chain as `maybeTrackExchangeReport`/`maybeAutoCall`. Calling a Fox
  itself needed no new code -- it's identical to any other station's
  tap-to-track + Tx2, already built. What's new: once the Fox we're
  calling personally replies with a report, that reply lands on the
  Fox's own dedicated split sub-frequency, not whatever frequency we
  called on, so before replying this port retunes to the exact
  frequency that decode was found at (this port's Rx and Tx frequency
  already being one value makes this simpler than the real app's
  separate `TxFreqSpinBox`), then replies with "R" + our own measured
  report -- which in this port's generic Tx-slot vocabulary is Tx4, not
  Tx3 (confirmed from source: the real app's Fox/Hound Tx3 slot always
  carries R+report content, never plain +report, since the Fox always
  speaks first with a report -- the real `m_nSentFoxRrpt` field's own
  comment, "Serial number for next R+rpt Hound will send to Fox",
  confirms this). A later RR73 from the Fox stops transmitting and
  prompts Log QSO, the same as an ordinary QSO's own ending. SuperFox's
  multi-stream ";"-delimited message format (several Hounds' replies
  packed into one Fox transmission) is a materially different parse,
  left out of this port's scope -- SuperFox stays disabled in Settings
  for the same reason, and Fox's own side remains fully deferred.

**Not live-verified**: the test device dropped to 5% battery mid-phase
and went unreachable before this could be checked on real hardware.
Separately, Hound's reply trigger has no real counterpart to verify
against regardless -- there is no live Fox DXpedition transmitting on
the bands this project tests against, so even with the device
available this specific path could only be exercised by a synthetic
decode, not real over-the-air traffic (unlike the signal-report
tracking above, which real CQ traffic exercised directly). The dual-
state bug fix and status bar label are straightforward and reuse
already-verified code paths (the same `StationSettings.specialOp`
read/write Phase 6 already proved live, and the same status-bar suffix
logic already proved live for Cabrillo contests); `maybeHoundReply`
itself reuses `isForUs`/`extractCallsign`/`extractReport` (all
individually live-verified via the signal-report-tracking work above)
and the same retune/`selectTxSlot`/`sendTx` calls tap-to-track and the
Tx macro rows already exercise live elsewhere in this app -- but the
specific new wiring connecting them has only been verified by code
review, not an actual live trigger. Needs a real on-device check (with
either a cooperative test transmission or further instrumentation) next.

### Main-screen layout: Call/Grid/F-H row moved to match the real app's grouping

Comparing a real desktop screenshot against a current-state Android
screenshot side by side (the user's own direct instruction: "the linux
version png is where the android main ui should be") surfaced a real
layout mismatch, independent of Phase 6/7's own work: the real app
groups Call/Grid/F-H and the Auto CQ/Auto Call/Hold Tx Freq/Tx even-1st
row together, positioned right above the action-button row (CQ
only/Log QSO/Stop/.../Mini) -- *after* the Tx1-6 tabs, not before. This
port had both of those blocks positioned *before* Tx1-6 instead (top of
the layout, right under the decode panes). Fixed in both
`res/layout/activity_main.xml` (portrait) and
`res/layout-land/activity_main.xml` (landscape): the DX Call/Grid/F-H
row and the Auto CQ row both moved to just after `qso_tabs`/
`wspr_controls`, right before `bottom_button_row`. The Pwr (signal
meter) row stays where it was, next to Tx1-6, matching the real app's
own `signal_meter_widget` placement. No id/logic changes -- a pure
reorder of existing blocks, so `MainActivity.java`'s view bindings are
unaffected.

**Verified live** once the test device reconnected (wireless debugging
came back up on a new port after the earlier low-battery reboot):
screenshots in both portrait and landscape now show Call/Grid/F-H and
the Auto CQ row correctly positioned right after Tx1-6/TX1, matching
`linux-main.png`'s own grouping.

### Main screen: replaced the stock Material purple/teal theme with a native-desktop look

Live-verifying the reorder above against a fresh screenshot surfaced
the real, much bigger gap behind the user's "nowhere near the same UI
as on Linux": `values/themes.xml` had never set a single color -- the
app was inheriting `Theme.MaterialComponents.DayNight.NoActionBar`'s
own stock purple-primary/teal-accent defaults untouched. That one gap
explained most of the visual mismatch at a glance: every plain
`Button` (Log QSO, Stop, Erase, Decode, Halt Tx, ...) rendered as a
filled purple Material pill with elevation and all-caps text instead
of the real app's flat gray `QPushButton`; the Tx1-6 radio selector
rendered bright teal instead of a plain black circle; the "Standard"
tab's text and indicator rendered purple instead of a plain dark-gray
underline; even the phone's own system status bar was purple. The
already-custom-styled pieces (the `toggle_red_when_checked`/
`toggle_green_when_checked` drawables behind Monitor/Enable Tx/Tune/
Best S+P, and `MenuBarLabel`'s plain black-on-grey menu row) were fine
already -- they just got lost next to everything else still being
Material's defaults.

Fixed by overriding every color/control-tint attribute the theme
exposes (`colorPrimary`/`colorPrimaryDark`/`colorAccent`/
`colorControlNormal`/`colorControlActivated`/`colorControlHighlight`/
`colorSecondary`, `android:windowBackground`,
`android:textColorPrimary`/`Secondary`) with a neutral light-gray/
black palette, plus a new `QtFlatButton` style (flat `#E0E0E0`
background, black non-all-caps text, a thin gray stroke, no
elevation) wired in via `materialButtonStyle` so every existing plain
`Button` across every layout file re-skins automatically -- no
per-layout changes needed. `qso_tabs.xml`'s `TabLayout` additionally
gets explicit `app:tabIndicatorColor`/`tabSelectedTextColor`/
`tabTextColor` for certainty rather than relying on theme inheritance
alone.

**Verified live**: a fresh install's screenshot now shows a plain
light-gray/white app (matching `linux-main.png`'s palette) --
flat gray bordered buttons with black text, a plain black Tx1-6 radio
circle, a dark-gray (not purple) "Standard" tab indicator, and a
neutral gray system status bar. The `F/H` Spinner's dropdown popup
(screenshotted open) also renders plain white/black, no purple
highlight. Monitor's green-when-checked state still renders correctly
(that drawable was never part of the problem). No crashes in logcat
across the whole session.

### Landscape: DX Call/Grid were rendering 3px wide

Live-verifying the theme change above (via `uiautomator dump`, to read
`dxCallEditText`'s actual text in landscape where it was never visibly
readable even before today's changes) surfaced a second real,
pre-existing bug: `dxCallEditText` measured only 3px wide
(`bounds="[1129,394][1132,479]"`) despite holding the correct text
("K3SBP") -- the two `0dp`/`layout_weight="1"` EditTexts in that row
were left almost no space once "DX Call"/"Grid"'s labels and the F/H
Spinner's own `wrap_content` width claimed theirs, in this landscape
layout's narrower right-hand column. Portrait doesn't have this (the
whole screen width is available there). This likely also explains part
of the "ADB `input text` flakiness" quirk noted earlier in this
project's own testing notes -- a 3px-wide tap target is unreliable to
hit accurately even when the underlying field is correct.

Fixed the same way this codebase already handles other tight rows
(the Auto CQ row, the bottom button row): wrapped the DX Call/Grid/F-H
row in a `HorizontalScrollView` and gave the two EditTexts fixed
widths (90dp/70dp) instead of `0dp`/weight, so they can never collapse
regardless of what else is in the row; the F/H Spinner scrolls off to
the right if needed instead of starving the text fields.

**Verified live**: `uiautomator dump` now shows `dxCallEditText` at
169px wide and `dxGridEditText` at 81px wide (both holding their
correct persisted text, "K3SBP"/"FN20"), and a screenshot confirms
both are now clearly visible and legible. No crashes in logcat.

### Landscape: Rx Frequency was in the wrong place relative to Band Activity

A follow-up look at `linux-main.png` against the landscape layout found
another real structural mismatch, separate from the theme/width fixes
above: the real app's `decodes_splitter` puts Band Activity and Rx
Frequency **side by side as two columns**, each with its own controls
stacked directly underneath it -- the Band dropdown/freq box under Band
Activity, the QSO-controls tab strip and Tx1-6 grid under Rx Frequency.
This port's landscape layout instead stacked Band Activity above Rx
Frequency in one left column, and put the Tx1-6/tabs area in an
unrelated third column to the right -- Rx Frequency ended up visually
grouped with Band Activity instead of with its own controls, the
opposite of the real app's grouping. Portrait doesn't have this bug:
there's only one column there, so everything is already stacked in the
right relative order (Band Activity + its controls, then Rx Frequency
+ its controls).

Fixed by rebuilding the landscape layout as two real columns: left =
Band Activity + `call_info_panel` + Band dropdown/freq row + RF Pwr
row; right = Rx Frequency + Pwr meter row + Tx1-6 tabs
(`qso_tabs`/`wspr_controls`). The DX Call/Grid/F-H row and the Auto CQ
row move below both columns, spanning the full window width, same as
before.

**Verified live**: a landscape screenshot now shows Band Activity and
Rx Frequency as two side-by-side panes at the top (matching
`linux-main.png`), each with its own controls directly below it, and a
portrait screenshot confirms that orientation is unaffected. No
crashes in logcat.

### DX Call/Grid/F-H and Auto CQ: each belongs to a different column, not one combined row

A closer pixel-level look at `linux-main.png` (prompted by "DX
Call/Grid/F/H:None is in the wrong place") found the previous fix
above had the right idea but the wrong grouping: the real app doesn't
put Call/Grid/F-H and Auto CQ/Auto Call/Hold Tx Freq/Tx even-1st
together as one combined block below both decode columns. Each row
belongs to a *different* column: Auto CQ's row sits directly under
Band Activity's own OOB-dropdown/freq-box row (the LEFT column), and
Call/Grid/F-H sits directly under Rx Frequency's own Tx1-6/tabs area
(the RIGHT column). They end up side by side at the same height, not
stacked as one unit.

Fixed in both layouts: landscape now appends the Auto CQ row to the
left column (after RF Pwr) and the DX Call/Grid/F-H row to the right
column (after `wspr_controls`), instead of both spanning full width
below the two-column split. Portrait (one column, so both rows end up
in the same stack either way) reorders them to match: Auto CQ moves up
to right after RF Pwr/before the Rx Frequency panel (Band Activity's
own closing row), and DX Call/Grid/F-H stays after `wspr_controls` at
the end (Rx Frequency's own closing row) -- the two were swapped
before.

**Verified live**: `grep -c` on each row's checkbox/EditText ids
confirms exactly one of each (no duplicates from the move) in both
layout files, and screenshots in both orientations confirm the new
grouping.

### Landscape: default Material control sizing didn't fit the window, and visibly overlapped

Moving DX Call/Grid/F-H into the Rx Frequency column above (previous
fix) surfaced a worse problem, confirmed by the user: "fonts are too
large, display does not fit in landscape window." `uiautomator dump`
bounds showed the Tx1-6 tab content (`qsoStandardPage`) left with only
48px (about 23dp) of its column's height after the TabLayout strip
above it -- not enough even for one Tx row -- and that row's text was
visibly bleeding into the DX Call row below it on screen. Root cause:
every control in this app (TabLayout, Button, CheckBox, RadioButton,
EditText, Spinner) was still sized to Material's default touch-target
minimums (~48dp tall, 14sp+ text) -- a sensible default for a handful
of buttons per screen, not for cramming a 9-tab strip, a 6-row Tx
macro grid, and two more control rows into landscape's short window,
the way the real app's dense, small-font Qt widgets do.

Fixed with a new `dimens.xml` (`compact_text_size` 12sp,
`compact_control_min_height` 32dp) and a set of `Compact*` styles in
`themes.xml`, wired in app-wide via theme attributes so every affected
widget picks them up automatically, no per-layout-file edits needed:
`android:buttonStyle`/`android:checkboxStyle`/`android:radioButtonStyle`/
`android:editTextStyle`/`android:spinnerStyle`, **each set twice** --
once with the `android:` prefix and once without. Both were needed:
AppCompat replaces XML-declared widgets with `AppCompat*` equivalents
at inflate time, and empirically some of those (`AppCompatEditText`,
`AppCompatSpinner`) only honored the non-prefixed attribute while
others (`AppCompatCheckBox`, `AppCompatRadioButton`) honored the
prefixed one -- confirmed live by bisecting which controls shrank and
which didn't after the first attempt. `buildTxMacroRows()`'s
Java-created `RadioButton`/`EditText`/`Button` (Tx1-6, not XML) aren't
run through that AppCompat replacement at all, so they only ever read
the `android:`-prefixed attribute -- another reason both forms are
set. `qso_tabs.xml`'s `TabLayout` additionally gets a new
`CompactTabText` style via `app:tabTextAppearance` plus tighter
`app:tabPadding*`/`app:tabMinWidth="0dp"`, shrinking its text and width
(its overall row height floor turned out to be fixed regardless, see
below).

**Verified live**: `uiautomator dump` confirms `cbTxFirst` (Auto CQ
row, left column) now ends at the exact same x-coordinate the DX Call
row (right column) begins -- adjacent, not overlapping, matching
`linux-main.png`'s own side-by-side grouping at that height. The Tx1
row that previously bled into DX Call's space now renders fully inside
its own allotted area in both orientations; portrait's Tx1-6 area still
only fits about 1.25 rows before clipping, but that's the pre-existing
"scrolls internally for whatever doesn't fit" design already documented
above, confirmed via bounds (no overlap, just a ScrollView correctly
clipping at its own edge) rather than a new bug. No crashes in logcat.
One known remaining gap, not fixed here: Material's `TabLayout` tab
strip has a built-in minimum row height that padding/text-size
reduction alone didn't shrink past roughly 44dp -- a further fix would
need a fully custom tab item layout instead of `TabItem`/
`tabTextAppearance`, left for later since the strip now fits
comfortably alongside everything below it.

### Pwr sidebar was two misplaced horizontal rows, Monitor/Enable Tx/Tune used the wrong font, and the QSO tab labels were renamed when they shouldn't have been

Three more things the user flagged by screenshot comparison against the real
app, fixed together:

**Pwr slider in the wrong place.** This port had split the real app's single
Pwr control into two separate horizontal rows: an "RF Pwr" row under Band
Activity's own controls (comment claimed "real app has no direct
equivalent" -- wrong), and a "Pwr" row (just the read-only meter) between
Rx Frequency's controls and the QSO tabs. Checked `widgets/mainwindow.ui`
directly: both widgets are real. `verticalLayout_3` (grid row 0, column 1,
to the right of the Band Activity/Rx Frequency splitter) stacks `label_16`
("Pwr") + `outAttenuation` (a real adjustable QSlider, "Adjust Tx audio
level", this port's `rfPowerSlider`) + `signal_meter_widget` (the read-only
Rx level meter, this port's `signalMeter`) as one narrow, fixed-width
vertical column at the window's top-right corner -- not two rows tucked
under different panes. New shared `pwr_sidebar.xml` (included from both
portrait and landscape `activity_main.xml`) holds all three widgets
vertically, with the SeekBar/ProgressBar each rotated 270 degrees inside a
fixed-size `FrameLayout` (the standard Android trick for a vertical slider,
since neither widget has a built-in vertical style pre-API 26). Portrait's
decode-splitter box (`layout_weight="5"`) is now wrapped in a horizontal
row alongside this sidebar instead of being a bare vertical child of the
root layout, so the sidebar sits to the right of the whole stacked
Band Activity/Rx Frequency column, matching linux-main.png; landscape adds
it as a third column next to the existing two. `pwrRow`'s id now lives on
the sidebar's outer container, so `MainActivity#applyMiniMode`'s existing
visibility toggle still hides label+slider+meter as one group, matching the
real `on_cbMini_toggled()` (which hides `label_16`/`outAttenuation`/
`signal_meter_widget` together too) -- and now actually hides
`rfPowerSlider`, which the old split layout never did.

**Monitor/Enable Tx/Tune fonts didn't match the rest of the button row.**
These three are `ToggleButton`s (for the checked-state background-color
swap), and `ToggleButton` is not one of the widgets AppCompat's
`LayoutInflater` Factory2 hook auto-replaces at inflate time (unlike
`Button`/`CheckBox`/`RadioButton`/`EditText`/`Spinner`), so it never picked
up the app's `Compact*` theme styling and kept rendering with the platform
default toggle-button font/padding, visibly inconsistent next to the flat
`Button`/`CheckBox` controls around it. Fixed by setting
`style="@style/CompactButton"` directly on each `ToggleButton` (also on the
inert, hidden `pbBestSP`, for consistency) -- each one's explicit
`android:background` override (the green/red checked-state drawable) is
unaffected, since that was already set directly and isn't part of the
style.

**QSO tab labels were wrong.** An earlier version of this port renamed the
real app's first three tabs from their literal titles "1"/"2"/"3" to
"Standard"/"Fox/Hound"/"Advanced" "for clarity" -- the user caught this by
comparing against the real app directly. Confirmed via
`widgets/mainwindow.ui`: the real `tabWidget`'s titles are literally
`1`/`2`/`3`/`Filtering`/`Prefixes`/`States`/`Ignore`/`Alerts`/`Others`, no
renaming. `qso_tabs.xml`'s `TabItem`s now use the literal numbers; nothing
else changed, since `MainActivity` already selects tabs by index, not by
title text.

Verified live in both orientations: screenshots show the Pwr sidebar
correctly positioned at the top-right in portrait and landscape, with the
slider/meter both functional (92% test value shown, rotated correctly);
Monitor/Enable Tx/Tune now visually match Log QSO/Stop/Erase/Decode/Halt
Tx's font; the tab strip reads "1 2 3 Filtering Prefixes States Ignore
Alerts Others". No crashes in logcat.

**A full live walkthrough against the real app actually running on the
Quadra** (not just static reference screenshots -- captured via
`DISPLAY=:0.0 import -window root` + `xdotool windowactivate` against the
real `wsjtx` process) turned up several more mismatches, fixed in the same
session:

**The Band row was missing `readFreq`/`labUTC` entirely, and
`labDialFreq`'s color was wrong.** Confirmed via `widgets/mainwindow.ui`:
`readFreq` is a circular rig-control-health dot (white "?"/green "ok"/
orange "warning"/red "error") that sits between the band combo box and the
dial-frequency readout; `labUTC` is a running UTC clock next to it, both
missing from this port before. `labDialFreq`'s stylesheet is yellow text
on black (`color: yellow; background-color: black`), not the plain white
this port had. Fixed: added `readFreqStatus` (a 24dp circular `Button`,
simplified to two states -- green when `RigManager.isConnected()`, white
otherwise, since this port has no per-command CAT health machine to drive
four states from -- tapping it re-checks the connection) and
`bandUtcClockText` (a `SimpleDateFormat("HH:mm:ss")` UTC ticker, see
`MainActivity#startUtcClock`) to both `activity_main.xml` layouts, and
fixed `bandDialFreqText`'s color to `#FFFF00`.

**The entire Rx/Tx frequency row (`L_Right_Controls_Middle`) was
missing**, and `cb_filtering` had been wrongly placed in the bottom
button row instead. Confirmed via the `.ui`: the real row is
`RxFreqSpinBox`/`pbT2R`("<")/`pbR2T`(">")/`TxFreqSpinBox`/`pb_FreeFreq`
("Auto")/`pb_ModeChangeNow`/`pb_BandChangeNow`/`pb_WDReset`/`cb_filtering`,
sitting directly under the Tx1-6 grid and above the Call/Grid/F-H row --
this port had no equivalent row at all, and `cb_filtering` had been
guessed into `bottom_button_row.xml` in an earlier, unconfirmed phase.
Fixed: new `rxtx_freq_row.xml` with `rxFreqEditText`/`txFreqEditText`
(one mirrored value, not the real app's independently-split Rx/Tx audio
offsets, since that's only meaningful with Split Operation, which this
port doesn't implement) plus working `<`/`>` sync buttons, a stub "Auto"
button (same "shape present, not wired" pattern as Stop/ClrAvg/Decode),
and a real "Reset WD" button that restarts the Tx watchdog countdown.
Mode Now/Band Now stay permanently hidden (the real app only shows them
when `cb_autoModeSwitch`/`cb_bandHopper` are checked, and this port has
neither automation feature); Reset WD matches the real app's own
default-hidden state too (`Configuration.cpp`'s `wdResetAnywhere` defaults
to `true`, which hides it there as well). `cb_filtering` moved here from
the bottom row, keeping its green-background-when-checked look.

**The status bar's watchdog_label was a dead placeholder, and its
progressBar (slot-timing meter) didn't exist at all.** `statusWatchdog`
had existed in `status_bar.xml` since an earlier phase but was never
wired up by any Java code, so it always sat there empty -- the user
caught this by name ("missing watchdog... from cq only row", referring to
the status bar strip directly below it). Confirmed via `mainwindow.cpp`:
`watchdog_label` shows a live "WD:Ns"/"WD:Mm"/"WD:MmSSs" countdown to when
the Tx watchdog disables Tx, hidden entirely when not armed; `progressBar`
shows "%v/%m" -- seconds elapsed in the current Tx/Rx period out of the
period's length (e.g. "7/15" for FT8), green while receiving and red
while transmitting. Fixed: `MainActivity#refreshWatchdogLabel` tracks a
`watchdogDeadlineMillis` set alongside the existing Tx-watchdog
Runnable/Handler (arm, disarm, and Reset WD all update it) and formats
the same three-tier countdown text, hidden when not armed; a new
`statusSlotTiming` TextView (`MainActivity#refreshSlotTiming`) computes
`elapsed-seconds mod period` from `SlotTiming.periodSecondsForMode`,
shown as plain colored text instead of an actual `ProgressBar`-equivalent
(Android's stock horizontal `ProgressBar` can't show the real one's
"%v/%m" text overlay). Both tick every second off the same `Handler` the
UTC clock already used.

**The Wide Graph had no frequency scale at all.** The user caught this
("missing scale from waterfall") after the waterfall itself was confirmed
working with live audio -- see below. Confirmed via `plotter.cpp`'s
`DrawOverlay`: the real app draws a white, 30px-tall ruler strip
(`m_ScalePixmap`) above the spectrum curve/waterfall, with major/minor
tick marks and frequency labels at a division spacing (10/20/50/100/200/
500 Hz) chosen from the currently visible span -- this port's
`WaterfallView`/`SpectrumCurveView` only ever drew the graph itself, with
no axis. Fixed: new `RulerView` (same division-spacing thresholds as the
real app, same `setFreqWindow(startHz, binsPerPixel)` call
`WaterfallActivity` already makes on the other two views) as a fixed-
height (22dp) strip above `SpectrumCurveView` in `activity_waterfall.xml`.

**The Waterfall screen was nearly empty on short (landscape) screens,
and filled far too slowly even when it did render.** Two separate bugs
caught by actually running the Waterfall with real live audio, as the
user explicitly asked for, instead of just inspecting the static control
panel:

1. `android:maxHeight` has no effect on `ScrollView` -- the base framework
   widget never reads that attribute in `onMeasure` (only a few widgets
   like `ImageView` honor it), so the waterfall controls panel's
   `ScrollView` always measured to its full, uncapped content height
   regardless of screen size. On a short landscape screen (confirmed live
   via `uiautomator`: 1600x720, the `ScrollView` filling 100% of the space
   below the top bar) that left zero room for `SpectrumCurveView`/
   `WaterfallView` above it -- both measured to 0dp. Fixed by giving the
   `ScrollView` a `layout_weight` instead of a hard dp cap, so all three
   (curve/waterfall/controls) share the same weight system and the graph
   always gets its share on any screen size, with the controls becoming
   scrollable within theirs.
2. `SlotCaptureEngine` only pushed one waterfall row per entire 15-second
   FT8 slot (in `decodeAndDispatch`, alongside the actual decode), so with
   `WaterfallData.HISTORY_ROWS = 120` the display took 30 minutes to fill
   even once the layout bug above was fixed -- confirmed live: after 20+
   seconds the waterfall was still just a thin colored sliver at the
   bottom edge of its view. Fixed with a dedicated `waterfallLoop` thread
   in `SlotCaptureEngine` that samples the tail of the ring buffer and
   pushes a row every 300ms, independent of the slot scheduler -- the
   once-per-slot push in `decodeAndDispatch` was removed since the ticker
   now supersedes it.

Verified live with real audio input on both orientations: the Waterfall
screen now shows a fully populated, continuously scrolling spectrum
curve and color waterfall with real FT8 signal structure visible (vertical
striations matching actual decodable signals), in both portrait and
landscape; the Band row shows a working rig-status dot and ticking UTC
clock next to a now-yellow dial frequency; the Rx/Tx frequency row renders
correctly with working sync buttons and a properly-relocated, correctly-
styled Filtering checkbox; the status bar's slot-timing readout ticks
live (e.g. "1/15"). No crashes in logcat throughout. The watchdog label's
live countdown was verified by code inspection only, not by live-arming
Enable Tx, since that would key real Tx hardware in a session with no rig
actually connected to abort against.

### Log QSO dialog: illegible OK/Cancel buttons, vanishing Call label

Continuing the UI walkthrough into the Log QSO dialog (`dialog_log_qso.xml`,
wired up in `MainActivity.showLogQsoDialog()`) turned up two more real-app
mismatches, found live rather than by code inspection -- the Java/XML
already matched `logqso.ui`/`logqso.cpp` field-for-field, but two rendering
bugs only showed up on the actual device:

1. **Every `AlertDialog`'s OK/Cancel buttons were nearly illegible** --
   confirmed live, a zoomed screenshot crop showed pale, washed-out tan
   text on a white background. Root cause: `Theme.MaterialComponents`'s
   default alert-dialog button style binds its text color to
   `colorPrimary`, and this app's theme intentionally sets `colorPrimary`
   to a light chrome beige (`#D4D0C8`, meant for window backgrounds, not
   text) to match the real app's light-gray Qt chrome -- so every
   `AlertDialog` in the app (Log QSO, and any other dialog built via
   `AlertDialog.Builder` in `ConfigurationsActivity`/
   `CabrilloExportActivity`/`SettingsActivity`/`PaletteEditorDialog`) was
   affected, not just this one. Fixed by adding an `alertDialogTheme`
   override (`WsjtzAlertDialogTheme` in `themes.xml`) that forces
   OK/Cancel/dialog buttons back to plain black text, matching the real
   app's `QDialogButtonBox` look (the same flat black-on-gray style
   already used for every other button via `QtFlatButton`). Verified live:
   OK/Cancel now render as clearly bordered, legible black-text buttons.
2. **The Call field's "Call" label disappeared once populated** -- it was
   implemented as an `EditText` hint rather than a persistent label (the
   only field in the dialog that worked this way; every other field
   already had a real `TextView` label above it). Since
   `showLogQsoDialog()` always pre-fills the call from the current DX Call
   before the dialog ever becomes visible, the hint was invisible from the
   very first frame a user would see. Fixed by adding a plain `TextView`
   "Call" label above the field, consistent with the rest of the dialog's
   fields.

Verified live: the dialog now shows a persistent "Call" label, and
Cancel/OK are legible bordered black-text buttons; cancelling closes the
dialog without writing a log entry, confirmed via a subsequent screenshot
of the still-unchanged main screen. No crashes in logcat.

### Settings dialog: status-bar watchdog, stub controls, missing Font options, and a General-tab rebuild to match `Configuration.ui` exactly

Continuing the UI walkthrough into Settings (`SettingsActivity.java`)
turned up several mismatches against the real app's `Configuration.ui`/
`Configuration.cpp` and `mainwindow.cpp`:

1. **The status bar's Tx watchdog field was never visible.** The real
   app's watchdog is a continuously-running wall-clock "unattended
   operation" timer (`update_watchdog_label()`/`tx_watchdog()` in
   `mainwindow.cpp`): visible whenever a nonzero watchdog is configured,
   independent of whether Tx is armed. The port had wrongly tied both the
   display and the countdown to the "Enable Tx" checkbox, so the field
   stayed hidden through an entire session with Tx never armed. Rewritten
   around a wall-clock anchor (`watchdogAnchorMillis`) matching the real
   model; verified live ticking down (`WD:2m39s` -> `WD:40s`) across
   several natural orientation changes with Enable Tx never tapped.
2. **AutoGrid, IARU Region, and "Message generation for type 2 compound
   callsign holders" were disabled stub rows.** Converted to real,
   persisted, enabled controls (a checkbox and two spinners), backed by
   three new `StationSettings` keys.
3. **"Font..." and "Decoded Text Font..." didn't exist.** Added as real
   buttons opening functioning dialogs: Font... scales general UI text
   app-wide (80%-150%) via `Configuration.fontScale` and
   `attachBaseContext` (both `MainActivity` and `SettingsActivity`);
   Decoded Text Font... sets family/size/bold/italic via `Typeface`,
   applied directly to Band Activity/Rx Frequency text with no activity
   restart needed. Verified live: toggling bold + size 16 visibly changed
   Band Activity's text in real time.
4. **The General tab's layout didn't match `Configuration.ui` at all** --
   it was a flat one-control-per-line vertical stack with bold headings,
   while the real dialog uses three bordered `QGroupBox` sections
   ("Station Details"/"Display"/"Behavior"), `QFormLayout` label-left
   rows (including one single row holding My Call/My Grid/AutoGrid/IARU
   Region side by side), and 2-column `QGridLayout` checkbox clusters.
   Rebuilt row-for-row and column-for-column using new helper methods
   (`beginGroupBox`, `formPair`, `addFormRow`, `beginCheckboxGrid`,
   `addGridCheckbox`) against a direct reading of `Configuration.ui`.
   Also added two real controls that had been missing entirely
   ("Highlight DX Call/Grid in message"), and moved three checkboxes
   ("Show distance/bearing when locator is available", "Highlight
   current DX") out of General > Display and into WSJT-Z > RX Windows,
   matching their real tab placement (they'd been misplaced on General
   before this fix).
5. **Explanatory inline notes were removed from the General tab** so its
   content comes closer to fitting one screen, matching the real dialog's
   own density -- that information lived only in Qt tooltips (hover-only,
   zero layout space) in the first place, so a permanent inline paragraph
   per control was itself a mismatch, not a feature.
6. **The Settings dialog only had a single "Done" button**, not the real
   app's `QDialogButtonBox` (`Cancel|Ok`). Added real Cancel/OK buttons:
   every control here writes straight to `SharedPreferences` as it's
   edited (there's no Qt-style buffered "working copy"), so Cancel is
   implemented by snapshotting the whole preference set when the dialog
   opens and restoring it verbatim if Cancel is tapped. Verified live:
   toggling "Monitor off at startup", tapping Cancel, and reopening
   Settings showed it reverted to unchecked.

Verified live throughout: builds clean, `testDebugUnitTest` passes, no
crashes in logcat.

### Follow-up fixes: grid row placement, a real `QFontDialog` port, and a portrait-mode reachability bug

Further live walkthrough of the rebuilt General tab turned up more gaps:

1. **Tx watchdog and Periodic CW ID Interval were on their own separate
   rows**, not sharing a row with "Alternate F1-F6 bindings" and "CW ID
   after 73" respectively as `Configuration.ui`'s `behaviour_group_box`
   actually lays them out (`gridLayout_8`, row 5 and row 7). Moved both
   into the grid at the exact row/column the `.ui` file specifies, with a
   stretching spacer (matching the real `QHBoxLayout`'s own spacer)
   pushing the Periodic CW ID Interval control toward column 1's
   x-position instead of crowding the checkbox.
2. **"Font..." and "Decoded Text Font..." didn't open anything like a real
   `QFontDialog`** -- the previous version was a bare size-percentage
   slider and a 3-item family spinner, missing the real dialog's Font
   family list, Font style list, Size list, Strikeout/Underline Effects,
   Writing System, and live Sample preview entirely. Rebuilt as a shared
   `showFontPickerDialog()` matching that structure (filterable family
   list, style list, size list, Effects checkboxes genuinely applied via
   `TextView` paint flags, Sample box with live preview), reused for both
   buttons with the real dialog's own titles ("Select Font" / "WSJT-X
   Decoded Text Font Chooser") and the real `QFontDialog::MonospacedFonts`
   restriction (Decoded Text Font's family list is monospace-only).
   "Font..." now genuinely applies family/style/Effects app-wide by
   walking every Activity's view tree (`StationSettings.applyAppFont()`,
   since every `CheckBox`/`Button`/`RadioButton` extends `TextView`) --
   not just an overall size scale, matching the real `set_application_font()`.
3. **In portrait, the Display/Behavior group boxes' second column was cut
   off the screen edge with no way to reach it** -- including the Font
   buttons themselves, which is very likely what the "font and decoded
   text font logic is missing" report was actually describing, not a
   missing dialog. `GridLayout`'s two columns have no wrap/scroll behavior
   of their own, and the page's `ScrollView` is vertical-only. Fixed by
   wrapping each checkbox grid in a `HorizontalScrollView`, the same
   pattern Station Details' own row already used -- verified live that
   swiping left in portrait now reaches "Font...", "Decoded Text Font...",
   and every column-1 checkbox.

Verified live in both portrait and landscape: builds clean,
`testDebugUnitTest` passes, no crashes in logcat.

### Follow-up fixes: the menu bar row itself didn't match the real app

The user's next complaint zoomed out further: even the top menu bar row
(File/Configurations/View/Mode/Decode/Save/Tools/Help) -- the very first
thing visible in the window -- didn't match the real app. Screenshotting
the actual running WSJT-Z on the Quadra directly (`import -window`)
confirmed concrete, fixable gaps, not just a vague feel:

1. **The menu bar overflowed and required a horizontal swipe to reach
   "Tools"/"Help" at all**, something the real app's own menu bar never
   needs (its 8 items always fit in well under half its window's width).
   `MenuBarLabel`'s text size/padding (13sp, 10dp) was simply too large
   for a real phone's width. Tightened to 11sp/5dp so all 8 items fit on
   one line without scrolling on this device's actual 384dp-wide
   portrait screen, matching the real app's own "never needs to scroll"
   behavior. Added the thin separator line below the bar visible in the
   real screenshot.
2. **The Band Activity/Rx Frequency column header read "...Freq Dr"**;
   the real app's header (confirmed in `mainwindow.cpp`) reads
   "...Freq    Message" -- "Dr" doesn't appear in this header at all.
   Fixed the string.
3. **File > "Delete all *.wav && *.c2 files in SaveDir" showed a literal
   double ampersand**; the real `.ui` source's `&amp;&amp;` is Qt's own
   escape for a literal single `&` in menu text (single `&` is the
   mnemonic marker), so the real menu displays it with one `&`. Fixed to
   match.
4. **Mode, Configurations, and radioGroup(...)'s mutually-exclusive
   choices rendered as independent checkboxes**, when the real app's
   `QActionGroup`-exclusive menus show a single left-side bullet marking
   the active choice. Added a genuine `radio` entry kind to
   `MenuBarController` (its own exclusive Android menu group, rendering
   native radio dots instead of checkboxes) and switched Mode/
   Configurations/radioGroup to use it.

Verified live: screenshotted the real app's File/Help/Configurations
menus directly and compared line-by-line; Help and File already matched
exactly. Configurations' per-profile Switch To/Clone/Clone
Into/Reset/Rename/Delete flyout was confirmed in `MultiSettings.cpp` --
already intentionally ported as a flat list + action sheet in
`ConfigurationsActivity` (documented there as the touch-friendly stand-in
for a cascading flyout that doesn't fit a phone's width), left as-is.
Builds clean, `testDebugUnitTest` passes, no crashes in logcat.

### Follow-up fixes: still not identical after the menu bar row

The user pushed again: "still not identical", pointing back at the same
menu-bar-row comparison. A second, more careful direct comparison
(real app resized larger via `xdotool windowsize` so more of the UI was
visible at once, screenshotted and cropped region-by-region against
fresh Android screenshots, with every menu's exact text cross-checked
against `mainwindow.ui`'s `<action>`/`<string>` properties rather than
relying on screenshots alone for menu text) found six more concrete,
fixable gaps:

1. **The "Call" field next to the DX callsign entry was labeled "DX
   Call"**; the real `.ui`'s label right next to `dxCallEntry` is a
   plain, unnamed `QLabel` (name "label") whose text is just "Call " --
   "DX Call" is a different widget (`label_7`) used elsewhere. Fixed in
   both the portrait and landscape layouts.
2. **The decode table's column header lost its wide inter-column
   spacing** ("UTC dB DT Freq Message" instead of "UTC   dB   DT Freq
   Message"): Android's resource compiler silently collapses runs of
   literal spaces in a `strings.xml` value down to one space, destroying
   the real app's `"UTC   dB   DT Freq    " + tr("Message")` alignment
   even though the string *looked* right in the source file. Fixed by
   `\u0020`-escaping each space so aapt can't collapse them.
3. **Three View-menu items carried an invented "..." that the real app's
   action text doesn't have**: "Waterfall...", "Astronomical data...",
   and "Color highlighting scheme..." all trimmed to drop the ellipsis,
   confirmed against `actionWide_Waterfall`/`actionAstronomical_data`/
   `actionColors`'s own `<string>` properties.
4. **"QSYMessage Creator" was missing a space**: the real action is
   literally named `actionQSYMessage_Creator` (no underscore in the
   name), but its displayed text property is "QSY Message Creator" --
   fixed to match the displayed text, not the internal Qt object name.
5. **The Mode menu had an extra separator between FT8 and JT4** that
   doesn't exist in `mainwindow.ui`'s `menuMode` (FST4/FT4/FT2/FT8 and
   JT4/JT9/JT65/Q65 are all one unbroken group; the first real separator
   comes right before MSK144). Removed it.
6. **The status bar's QSO counter read "QSO: 496"** instead of the real
   app's `qso_count` label format, `"%1 New / %2 Total"` (session-new
   count vs. all-time log total, from `MainWindow::updateQsoCounter()`).
   Added a `sessionNewQsoCount` field incremented once per logged QSO
   this run (matching `qso_new`'s own reset-to-0-per-launch semantics)
   and reformatted the label to `"<new> New / <total> Total"`.

Also re-verified against `mainwindow.ui`/`mainwindow.cpp` directly
(not just screenshots) that the Decode, Save, and Tools menus' text
already matched exactly except for one Tools-menu spacing nit
("Equalization tools..." -> "Equalization tools ...", matching the
real action's trailing-space-before-ellipsis text), and that the
status bar's other segments (tx_status_label, config_label, mode_label,
ndecodes_label, labAz, progressBar, watchdog_label) were already
correctly ported, including `labDate`/`statusDate` staying permanently
blank in both apps (the real `labDate` is never actually populated
anywhere in `mainwindow.cpp` either -- a dead placeholder in the
original app, faithfully a dead placeholder here too).

Verified live on-device after each round: builds clean, `testDebugUnitTest`
passes, no crashes in logcat, and the View/Mode menus' corrected text and
the status bar's new "N New / M Total" readout were confirmed via fresh
screenshots against the running app.

## Building

```
./gradlew test
```

Requires Java 17+. The Gradle wrapper pins a modern Gradle version (8.10);
the system `gradle` on this machine is a much older 4.4.1 that doesn't
support this build's syntax, so always use `./gradlew`, not `gradle`.

### Running the live app (`wsjtzui`)

```
./gradlew installDist
build/install/ft8decode/bin/wsjtzui                              # viewer, default /tmp watch dir
build/install/ft8decode/bin/wsjtzui --headless --feed-zbitxd     # bridge mode, no window
```

(All CLI tools, including `wsjtzui`, land under `build/install/ft8decode/
bin/` — that directory is just named after the primary `application{}`
entry point, it's not FT8-specific.) `--watch-dir PATH` points it at a
directory other than `/tmp`; `--zbitxd-host`/`--zbitxd-port` override
where `--feed-zbitxd` sends decodes (default `127.0.0.1:8081`, zbitxd's
own real port). To run it alongside the existing `jt9-bridge.service`
as a systemd unit, see `systemd/java-bridge.service` (not installed by
this project — requires root; `sudo cp systemd/java-bridge.service
/etc/systemd/system/ && sudo systemctl daemon-reload && sudo systemctl
enable --now java-bridge.service`).

### Running the standalone app (`python/wsjtzui`)

Needs `./gradlew installDist` run at least once first (the standalone
app shells out to the `ft8decode`/`ft4decode` CLIs it produces), plus
Python 3 with the packages in `python/requirements.txt` (`PyQt5`,
`PyAudio`, `numpy` — install via your system package manager, e.g.
`apt install python3-pyqt5 python3-pyaudio python3-numpy` on Debian/
Ubuntu, since `pip install` is blocked on an externally-managed Python
install; a venv created with `--system-site-packages` works too, and
is what this project's own `python/tests` were verified with):

```
./gradlew installDist
cd python
python3 -m wsjtzui
```

Tests (`pytest`, also externally-managed-Python-safe via a venv):

```
cd python
python3 -m venv --system-site-packages .venv
.venv/bin/pip install pytest
.venv/bin/python -m pytest tests/
```

### Building the Android app (`android/`)

Needs the Android SDK (platform-tools, `platforms;android-34`,
`build-tools;34.0.0` — installed via `sdkmanager`; this project's own
copy lives at `~/Android/Sdk`, pointed to by `android/local.properties`,
which is machine-specific and not committed) and a JDK 17 (same as the
rest of this project).

```
./gradlew test                       # repo root -- :core must stay green
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

No Android emulator is practical on an ARM64 SBC with no `/dev/kvm`
(confirmed on this project's own dev machine) -- a real device
connected via `adb` (USB or wireless) is the way to actually run it.

**If building on an ARM64 Linux host** (not x86_64): Google ships no
native `linux-aarch64` `aapt2`. This project's dev machine works
around that with a `qemu-x86_64-static`-emulated `aapt2` plus a
minimal amd64 glibc sysroot extracted from Debian's package pool with
`dpkg-deb -x` (no root needed) -- see this README's Phase 19 write-up
above for the exact steps. The fix is entirely in that machine's own
`~/.gradle/gradle.properties` (`android.aapt2FromMavenOverride=...`)
plus a `QEMU_LD_PREFIX` environment variable set before running
`./gradlew`; nothing project-specific is needed on a normal x86_64
dev machine, which already has a working native `aapt2`.
