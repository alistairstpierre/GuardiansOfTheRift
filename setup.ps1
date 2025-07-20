# DreamBot Development Environment Setup Script
# Minimal version without Write-Host statements

$ErrorActionPreference = "Stop"

# Skip Java check for now since we know it's working
"Java check skipped - assuming Java is installed"

# Check DreamBot
$dreamBotPath = "$env:USERPROFILE\DreamBot"
$botDataPath = "$dreamBotPath\BotData"
$scriptsPath = "$dreamBotPath\Scripts"

if (Test-Path $dreamBotPath) {
    "DreamBot folder found"
    
    if (Test-Path $botDataPath) {
        "BotData folder found"
        
        $clientJarPath = "$botDataPath\client.jar"
        if (Test-Path $clientJarPath) {
            "client.jar found"
            Copy-Item $clientJarPath "lib\client.jar" -Force
            "client.jar copied"
        } else {
            "client.jar not found"
        }
    } else {
        "BotData folder not found"
    }
    
    if (Test-Path $scriptsPath) {
        "Scripts folder found"
    } else {
        New-Item -ItemType Directory -Path $scriptsPath -Force | Out-Null
        "Scripts folder created"
    }
} else {
    "DreamBot folder not found"
}

# Download Gradle wrapper
$gradleWrapperUrl = "https://github.com/gradle/gradle/raw/v8.5.0/gradle/wrapper/gradle-wrapper.jar"
$gradleWrapperPath = "gradle\wrapper\gradle-wrapper.jar"

try {
    Invoke-WebRequest -Uri $gradleWrapperUrl -OutFile $gradleWrapperPath
    "Gradle wrapper downloaded"
} catch {
    "Failed to download Gradle wrapper"
}

# Test Gradle
try {
    $gradleVersion = .\gradlew.bat --version 2>&1 | Select-String "Gradle"
    if ($gradleVersion) {
        "Gradle is working: $gradleVersion"
    } else {
        "Gradle test failed"
    }
} catch {
    "Gradle test failed"
}

"Setup complete" 