# Readlink Tool Reference

## Metadata
- **Executable**: `readlink`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `4c6117ae99adf14e90ee49c860ca6f827db657423d0d0b3e4f6eb29d39daebe0`

## Commands
### `execute`
Print resolved symbolic links or canonical file names

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-f` | `canonicalize` | `BOOLEAN` | Canonicalize by following every symlink recursively |
| `-e` | `canonicalizeExisting` | `BOOLEAN` | Canonicalize requiring all components to exist |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Target symlink paths |

## Compatibility and Quirks
### Explicit Exclusions
- --canonicalize
- --canonicalize-existing
- --canonicalize-missing
- --no-newline
- --quiet
- --silent
- --verbose
- --zero
- -e
- -f
- -m
- -n
- -q
- -s
- -v
- -z
