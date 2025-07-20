# DreamBot New Script Generator
# This script creates a new DreamBot script template

param(
    [Parameter(Mandatory=$true)]
    [string]$Name,
    
    [string]$Description = "A DreamBot script",
    [string]$Author = "Your Name",
    [string]$Category = "MISC"
)

Write-Host "Creating new DreamBot script: $Name" -ForegroundColor Green

# Convert name to proper class name
$className = $Name -replace '[^a-zA-Z0-9]', ''
$className = $className.Substring(0,1).ToUpper() + $className.Substring(1)

# Create the script file
$scriptPath = "src\main\java\com\dreambot\scripts\$className.java"

$scriptContent = @"
// DreamBot Script: $Name
// This file contains a DreamBot script for $Description

package com.dreambot.scripts;

import org.dreambot.api.methods.Calculations;
import org.dreambot.api.methods.container.impl.Inventory;
import org.dreambot.api.methods.interactive.Players;
import org.dreambot.api.script.AbstractScript;
import org.dreambot.api.script.Category;
import org.dreambot.api.script.ScriptManifest;
import org.dreambot.api.utilities.Logger;

/**
 * $Description
 * 
 * @author $Author
 * @version 1.0
 */
@ScriptManifest(
    name = "$Name",
    description = "$Description",
    author = "$Author",
    version = 1.0,
    category = Category.$Category
)
public class $className extends AbstractScript {

    @Override
    public int onLoop() {
        // Check if player is logged in
        if (!Players.getLocal().isLoggedIn()) {
            Logger.warn("Player is not logged in!");
            return 1000;
        }
        
        // TODO: Add your script logic here
        Logger.info("Script is running...");
        
        return Calculations.random(1000, 2000);
    }
    
    @Override
    public void onStart() {
        Logger.info("$Name started!");
    }
    
    @Override
    public void onExit() {
        Logger.info("$Name stopped!");
    }
}
"@

# Create the file
New-Item -ItemType File -Path $scriptPath -Force | Out-Null
Set-Content -Path $scriptPath -Value $scriptContent

Write-Host "✓ Created new script: $scriptPath" -ForegroundColor Green
Write-Host "`nNext steps:" -ForegroundColor Cyan
Write-Host "1. Edit the script in Cursor" -ForegroundColor White
Write-Host "2. Build with: .\build-simple.ps1" -ForegroundColor White
Write-Host "3. Deploy with: .\build-simple.ps1" 