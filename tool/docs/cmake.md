# Cmake Tool Reference

## Metadata
- **Executable**: `cmake`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `600s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `1c5227af4edd22d8d689def545e18ee458260c0fd579eba2187967f38817e638`

## Commands
### `execute`
Cross-platform build system generator and driver

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--build` | `build` | `STRING` | Build a CMake-generated project binary tree |
| `-B` | `buildDir` | `STRING` | Explicitly specify a build directory |
| `-D` | `defines` | `STRING` | Create or update a CMake cache entry (<var>=<value>) |
| `-j` | `jobs` | `STRING` | Allow N parallel build jobs |
| `-S` | `sourceDir` | `STRING` | Explicitly specify a source directory |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `positionalArgs` | `STRING` | `false` | Additional cmake arguments or paths |

## Compatibility and Quirks
### Explicit Exclusions
- --build
- --check-system-vars
- --compile-no-warning-as-error
- --debug-find
- --debug-find-pkg
- --debug-find-var
- --debug-output
- --debug-trycompile
- --find-package
- --fresh
- --graphviz
- --help-command
- --help-command-list
- --help-commands
- --help-full
- --help-manual
- --help-manual-list
- --help-module
- --help-module-list
- --help-modules
- --help-policies
- --help-policy
- --help-policy-list
- --help-properties
- --help-property
- --help-property-list
- --help-variable
- --help-variable-list
- --help-variables
- --install
- --install-prefix
- --list-presets
- --log-context
- --log-level
- --no-warn-unused-cli
- --open
- --preset
- --profiling-format
- --profiling-output
- --system-information
- --toolchain
- --trace
- --trace-expand
- --trace-format
- --trace-redirect
- --trace-source
- --warn-uninitialized
