# Moving from Blood 0.0.19 to 0.0.21

Not done yet (24 Dec 2026). Everything runs on 0.0.19; 0.0.21 is installed beside it.

## What is known
- The state of 24 Dec 03:47 UTC: `check` of all 43 packages passes with both versions. 18 packages had all their tests run with both
  and fail the same ones in both (`bmc` 234 of 234).
- The other packages, on a copy of the published ones of 24 Dec afternoon: every test passes with both versions. Two failures on the
  way were not Blood's: two runs shared a folder in `mcstore`, and a test of `mctravel` was out of date. `mcstart` has no tests.
  `bmc` has grown to more than 800 tests since; those newer ones have not run with 0.0.21.
- The server takes about 3% more CPU time to build and is about 1% smaller.
- The three changes to our sources that 0.0.21 needed are in and work with both versions.

## With the script
`~/.cache/bmc-ws/blood-up/switch/blood-switch.sh`, on the machine this project is worked on. `DRY=1` only shows what would change,
`SKIP="NAME ..."` leaves machines of `~/.cache/bmc-ws/hosts` out (bench-host belongs to another project; machines that are gone too).
The way there and back was tried on a made-up setup, without the build; of the real ones only `prepare` was run.

1. `blood-switch.sh prepare` installs 0.0.21 beside 0.0.19. Nobody notices. New machines need it again.
2. Compare first: `check` and the tests of every package in a copy whose `workspace.blood` asks for 0.0.21.
3. `blood-switch.sh switch`, while nobody merges: under the merge lock it changes the version lines and `package.lock`, then builds.
4. `blood-switch.sh default` last, when no work on 0.0.19 is left: as `default`, 0.0.21 refuses workspaces that ask for 0.0.19.
5. `blood-switch.sh back` undoes 3 and 4.

## By hand
1. Unpack `blood-0.0.21-linux-x86_64.tar.gz` (SHA-256 `d04da5052614a835d88a8b8f8e6a49d1a0351bdb8d20b0428f71d397247ab53c`) from the
   releases of `anomalyco/blood` into `~/.blood/toolchains/v0.0.21`.
2. Change `toolchain: "0.0.19"` to `"0.0.21"` in `workspace.blood` and in `tools/` (`grep -rn 'toolchain:'`).
3. `package.lock`: Blood's own `tls` (used by `mctls`) is locked to the compiler. Run `blood pkg lock` with 0.0.21 in a copy.
4. `ln -sfn toolchains/v0.0.21 ~/.blood/default`, on every machine, last.

Afterwards measure again (`docs/BENCHMARKS.md`), and look whether 0.0.21 still copies silently when a pattern matches a local view.
