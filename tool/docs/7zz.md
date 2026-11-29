# 7zz Tool Reference

## Metadata
- **Executable**: `7zz`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `300s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `d32657a7a0e4cdc0a8aa57cafe474746944d76e861e753e9c902b9c9356fa886`

## Commands
### `extract`
Extract files from archive with full paths

- **Subcommand argv path**: `x`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-spd` | `disableWildcards` | `BOOLEAN` | Disable wildcard matching for file names |
| `--` | `endOfOptions` | `BOOLEAN` | Stop switches and @listfile parsing |
| `-o` | `outputDir` | `STRING` | Set output directory |
| `-y` | `yes` | `BOOLEAN` | Assume Yes on all queries |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `archive` | `STRING` | `true` | Archive file path |
| `files` | `STRING` | `false` | Archive member names |

### `extractFlat`
Extract files from archive without using directory names

- **Subcommand argv path**: `e`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-spd` | `disableWildcards` | `BOOLEAN` | Disable wildcard matching for file names |
| `--` | `endOfOptions` | `BOOLEAN` | Stop switches and @listfile parsing |
| `-so` | `stdout` | `BOOLEAN` | Write data to stdout |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `archive` | `STRING` | `true` | Archive file path |
| `files` | `STRING` | `false` | Archive member names |

### `info`
Show information about supported formats

- **Subcommand argv path**: `i`
- **Risk Override**: `READ_ONLY`

### `list`
List contents of archive

- **Subcommand argv path**: `l`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-ba` | `bare` | `BOOLEAN` | Suppress headers in technical listing |
| `-slt` | `technicalInfo` | `BOOLEAN` | Show technical information for l (List) command |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `archive` | `STRING` | `true` | Archive file path |
| `files` | `STRING` | `false` | Archive member names |
