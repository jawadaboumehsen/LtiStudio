# Curl Tool Reference

## Metadata
- **Executable**: `curl`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `120s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `1ccbd3dae948374ba8eef1ebda26c64b783ede50b463196e53666e0880bdac60`

## Commands
### `execute`
Transfer data from or to a server

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-C` | `continueAt` | `STRING` | Resumed transfer offset |
| `-fL` | `failAndLocation` | `BOOLEAN` | Fail fast on HTTP errors and follow redirects |
| `-fsSL` | `failSilentShowErrorLocation` | `BOOLEAN` | Fail fast, silent progress, show errors, follow redirects |
| `-o` | `output` | `STRING` | Write output to file |
| `--retry` | `retry` | `STRING` | Retry transient errors N times |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `urls` | `STRING` | `false` | Target URLs and operands |

## Compatibility and Quirks
### Explicit Exclusions
- --data
- --fail
- --include
- --output
- --remote-name
- --silent
- --upload-file
- --user
- --user-agent
- --verbose
- -A
- -O
- -T
- -V
- -d
- -f
- -i
- -o
- -s
- -u
- -v
