# Realpath Tool Reference

## Metadata
- **Executable**: `realpath`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `3e57a30f3d83065ac5a5feaf47b5c0fe94bac4207b9d9ce148caac7359b68a89`

## Commands
### `execute`
Print the resolved path

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-m` | `canonicalizeMissing` | `BOOLEAN` | Allow path components that need not exist |
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options before file paths |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --canonicalize-existing
- --canonicalize-missing
- --logical
- --physical
- --quiet
- --relative-base
- --relative-to
- --strip
- --zero
- -L
- -P
- -e
- -m
- -q
- -s
- -z
