# Run explicitly in the PowerShell session that will launch the configured dev pair.
# Env changes are process-local and inherited by child processes; existing values win.
if (-not (Test-Path Env:LASLOG_GATEWAY_SCOPED_END_ENABLED)) {
    $env:LASLOG_GATEWAY_SCOPED_END_ENABLED = 'true'
}
if (-not (Test-Path Env:LASLOG_SCOPED_END_ENABLED)) {
    $env:LASLOG_SCOPED_END_ENABLED = 'true'
}
