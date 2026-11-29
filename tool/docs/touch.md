# Touch Tool Reference

## Metadata
- **Executable**: `touch`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `7b8215bcfe35218b0c084d89a2e0c42d921b94a7d92af525e72bbb460c68b9dc`

## Commands
### `execute`
Create empty file or update file timestamps

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-d` | `date` | `STRING` | Parse STRING and use it instead of current time |
| `-c` | `noCreate` | `BOOLEAN` | Do not create any files |
| `-h` | `noDereference` | `BOOLEAN` | Affect each symbolic link instead of referenced file |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Target file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --date
- --no-create
- --no-dereference
- --reference
- --time
- -c
- -d
- -r
