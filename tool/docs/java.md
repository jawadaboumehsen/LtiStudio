# Java Tool Reference

## Metadata
- **Executable**: `java`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `8fa62e1fd852e1b127dd3298ef276cb7ee12ad9d07f6c311dae1ae28ce896a5b`

## Commands
### `execute`
Launch a Java application

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-jar` | `jar` | `STRING` | Execute program packaged in a JAR file |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `appArgs` | `STRING` | `false` | Arguments passed to the Java application |

## Compatibility and Quirks
### Explicit Exclusions
- --add-modules
- --class-path
- --describe-module
- --disable-
- --dry-run
- --enable-native-access
- --enable-preview
- --help-extra
- --list-modules
- --module-path
- --show-module-resolution
- --show-version
- --upgrade-module-path
- --validate-modules
