# Unzip Tool Reference

## Metadata
- **Executable**: `unzip`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `b582f2d782989a4d0105284b8032b076222eb29a6c141b5c53b792c864199396`

## Commands
### `execute`
List, test, and extract compressed files in a ZIP archive

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-d` | `directory` | `STRING` | Extract files into destination directory |
| `-l` | `list` | `BOOLEAN` | List archive files (short format) |
| `-o` | `overwrite` | `BOOLEAN` | Overwrite existing files without prompting |
| `-p` | `pipe` | `BOOLEAN` | Extract files to stdout pipe |
| `-q` | `quiet` | `BOOLEAN` | Quiet mode |
| `-t` | `test` | `BOOLEAN` | Test compressed archive data |
| `-tq` | `testQuiet` | `BOOLEAN` | Test compressed archive data quietly |
| `-v` | `verbose` | `BOOLEAN` | List verbosely / print version info |
| `-Z1` | `zipinfoNames` | `BOOLEAN` | List archive member names one per line |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `archive` | `STRING` | `true` | Path to ZIP archive |
| `members` | `STRING` | `false` | Optional archive member names to operate on |
