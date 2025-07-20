# DreamBot Script Build Script
# This script builds DreamBot scripts from the command line

param(
    [switch]$Clean,
    [switch]$Deploy,
    [switch]$Watch
)

Write-Host "DreamBot Script Builder" -ForegroundColor Green
Write-Host "=====================" -ForegroundColor Green

# Clean build if requested
if ($Clean) {
    Write-Host "Cleaning previous builds..." -ForegroundColor Yellow
    .\gradlew.bat clean
}

# Build the project
Write-Host "Building project..." -ForegroundColor Yellow
$buildResult = .\gradlew.bat build

if ($LASTEXITCODE -eq 0) {
    Write-Host "✓ Build successful!" -ForegroundColor Green
    
    # List compiled scripts
    $scripts = Get-ChildItem "scripts\*.jar" -ErrorAction SilentlyContinue
    if ($scripts) {
        Write-Host "`nCompiled scripts:" -ForegroundColor Cyan
        foreach ($script in $scripts) {
            Write-Host "  - $($script.Name)" -ForegroundColor White
        }
    }
    
    # Deploy to DreamBot if requested
    if ($Deploy) {
        Write-Host "`nDeploying to DreamBot..." -ForegroundColor Yellow
        .\gradlew.bat buildAndDeploy
        Write-Host "✓ Scripts deployed to DreamBot Scripts folder" -ForegroundColor Green
    }
    
    # Watch mode for development
    if ($Watch) {
        Write-Host "`nWatching for changes..." -ForegroundColor Cyan
        Write-Host "Press Ctrl+C to stop watching" -ForegroundColor Yellow
        
        $watcher = New-Object System.IO.FileSystemWatcher
        $watcher.Path = "src"
        $watcher.Filter = "*.java"
        $watcher.IncludeSubdirectories = $true
        $watcher.EnableRaisingEvents = $true
        
        $action = {
            Write-Host "`nFile changed, rebuilding..." -ForegroundColor Yellow
            .\gradlew.bat build
            if ($LASTEXITCODE -eq 0) {
                Write-Host "✓ Rebuild successful!" -ForegroundColor Green
            }
        }
        
        Register-ObjectEvent $watcher "Changed" -Action $action | Out-Null
        Register-ObjectEvent $watcher "Created" -Action $action | Out-Null
        Register-ObjectEvent $watcher "Modified" -Action $action | Out-Null
        
        try {
            while ($true) { Start-Sleep -Seconds 1 }
        } finally {
            Unregister-Event -SourceIdentifier $watcher
        }
    }
} else {
    Write-Host "✗ Build failed!" -ForegroundColor Red
    exit 1
} 