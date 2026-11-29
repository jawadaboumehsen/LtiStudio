# Make Tool Reference

## Metadata
- **Executable**: `make`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `600s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `d78b8f1d099fbcfb6f2f49ab87223b9b68fb3956642f92d6ec6de812e8afa965`

## Commands
### `execute`
GNU make utility to maintain groups of programs

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-C` | `directory` | `STRING` | Change to DIRECTORY before reading makefiles |
| `-j` | `jobs` | `STRING` | Allow N jobs at once |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `targets` | `STRING` | `false` | Make targets or variable assignments |

## Compatibility and Quirks
### Explicit Exclusions
- --always-make
- --check-symlink-times
- --debug
- --environment-overrides
- --ignore-errors
- --just-print
- --keep-going
- --no-builtin-rules
- --no-builtin-variables
- --no-keep-going
- --no-print-directory
- --no-silent
- --print-data-base
- --print-directory
- --question
- --silent
- --touch
- --trace
- --warn-undefined-variables
- -B
- -L
- -R
- -S
- -e
- -i
- -k
- -n
- -p
- -q
- -r
- -s
- -t
- -v
- -w
