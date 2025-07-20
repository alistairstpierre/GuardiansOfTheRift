# Simple Java Build Script for DreamBot

$sourceDir = "src\main\java"
$libDir = "lib"
$outputDir = "scripts"
$clientJar = "$libDir\client.jar"

# Create output directory
if (!(Test-Path $outputDir)) {
    New-Item -ItemType Directory -Force -Path $outputDir
}

# Check if client.jar exists
if (!(Test-Path $clientJar)) {
    Write-Host "ERROR: client.jar not found in $libDir"
    exit 1
}

# Find all Java files
$javaFiles = Get-ChildItem -Path $sourceDir -Filter "*.java" -Recurse
Write-Host "Found $($javaFiles.Count) Java files to compile..."

# Compile each Java file
foreach ($file in $javaFiles) {
    $className = $file.BaseName
    Write-Host "Compiling $className..."
    
    $jarFile = "$outputDir\$className.jar"
    $tempDir = "temp_build"
    
    if (Test-Path $tempDir) { 
        Remove-Item -Path $tempDir -Recurse -Force 
    }
    New-Item -ItemType Directory -Force -Path $tempDir
    
    # Set classpath to include all jars in lib
    $classpath = "$libDir/*"
    # Use an array for javac flags
    $javacArgs = @('-source', '8', '-target', '8', '-Xlint:deprecation')
    javac @javacArgs -cp $classpath -d $tempDir $file.FullName

    # Extract org.json classes into temp build dir for fat jar
    $jsonJar = Get-ChildItem -Path $libDir -Filter "json-*.jar" | Select-Object -First 1
    if ($jsonJar) {
        Write-Host "Extracting org.json classes from $($jsonJar.Name) into $tempDir..."
        jar xf $jsonJar.FullName
        Copy-Item -Path .\org -Destination $tempDir -Recurse -Force
        Remove-Item -Path .\org -Recurse -Force
    }
    
    if ($LASTEXITCODE -eq 0) {
        $manifestContent = "Manifest-Version: 1.0`nMain-Class: $($file.BaseName)`n`n"
        $manifestContent | Out-File -FilePath "$tempDir\MANIFEST.MF" -Encoding ASCII
        
        jar cfm $jarFile "$tempDir\MANIFEST.MF" -C $tempDir .
        
        Write-Host "Created $jarFile"
    } else {
        Write-Host "Failed to compile $className"
    }
    
    Remove-Item -Path $tempDir -Recurse -Force -ErrorAction SilentlyContinue
}

Write-Host "Build complete!" 