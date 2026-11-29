# Dtc Tool Reference

## Metadata
- **Executable**: `dtc`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `0ef74efe9f0de6c50a9792050247e55a18e0f674219bd4bb09927cd3c653f388`

## Commands
### `execute`
Device Tree Compiler

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-I` | `inFormat` | `STRING` | Input format (dtb, dts, fs) |
| `-o` | `outFile` | `STRING` | Output file path |
| `-O` | `outFormat` | `STRING` | Output format (dtb, dts, asm) |
| `-q` | `quiet` | `BOOLEAN` | Quiet warnings |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `inputFile` | `STRING` | `false` | Input DTB/DTS path |

## Compatibility and Quirks
### Explicit Exclusions
- --in-format
- --quiet
- -I
- -q
