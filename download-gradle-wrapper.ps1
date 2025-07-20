# Download Gradle Wrapper JAR
# This script downloads the Gradle wrapper JAR file needed for the project

$wrapperUrl = "https://github.com/gradle/gradle/raw/v6.9.4/gradle/wrapper/gradle-wrapper.jar"
$wrapperPath = "gradle\wrapper\gradle-wrapper.jar"

# Create directory if it doesn't exist
New-Item -ItemType Directory -Force -Path "gradle\wrapper" | Out-Null

# Download the wrapper JAR
Write-Host "Downloading Gradle wrapper JAR..."
Invoke-WebRequest -Uri $wrapperUrl -OutFile $wrapperPath

Write-Host "Gradle wrapper JAR downloaded successfully!"
Write-Host "You can now run: .\gradlew.bat build" 