# Guardians of the Rift - DreamBot Scripts

This project contains DreamBot scripts for Old School RuneScape automation, with a focus on the Guardians of the Rift minigame for Runecrafting training.

---

## 📋 Table of Contents

- [Quick Start](#quick-start)
- [Project Structure](#project-structure)
- [Setup Instructions](#setup-instructions)
- [Available Scripts](#available-scripts)
- [Development Guide](#development-guide)
- [API Reference](#api-reference)

---

## 🚀 Quick Start

1. **Clone the repository**
2. **Run setup**: `./setup.ps1` (Windows)
3. **Build scripts**: `./build-simple.ps1`
4. **Deploy**: Copy JAR files from `scripts/` to your DreamBot Scripts folder
5. **Run**: Load and run in DreamBot client

---

## 📁 Project Structure

```
GuardiansOfTheRift/
├── src/main/java/com/dreambot/scripts/
│   └── GaurdiansOfTheRift.java      # Main Guardians of the Rift automation
├── lib/                             # External libraries
│   ├── client.jar                   # DreamBot client (not tracked)
│   └── json-20240303.jar           # JSON library
├── scripts/                         # Compiled scripts output
├── build-simple.ps1                # Build script
├── setup.ps1                       # Setup script
└── README.md                       # This file
```

---

## ⚙️ Setup Instructions

### Prerequisites
- Java Development Kit (JDK)
- DreamBot client installed and launched at least once
- IDE (IntelliJ IDEA recommended)

### Installation Steps

#### 1. Install DreamBot Client
- Download and install DreamBot from the official website
- Launch DreamBot at least once to generate the BotData folder

#### 2. Configure Client Library
- **Manual**: Copy `client.jar` from `C:\Users\[YOUR_USER]\DreamBot\BotData\` to the `lib/` folder
- **Automated**: Run `setup.ps1` on Windows to automate the process

#### 3. Build and Deploy
- Build: `./build-simple.ps1`
- Deploy: Copy JAR files from `scripts/` to `C:\Users\[YOUR_USER]\DreamBot\Scripts\`

### ⚠️ Important Notes
- **`lib/client.jar` is NOT tracked in git** - This file is proprietary to DreamBot
- **Other JARs in `lib/` ARE tracked** - These are third-party libraries required for the project
- **First-time setup**: Windows users can run `setup.ps1` to automate copying `client.jar`

---

## 🎮 Script Overview

### **Guardians of the Rift** - Main Script

An advanced Runecrafting training script that automates the Guardians of the Rift minigame for optimal XP rates and rewards.

#### **Key Features**
- **Complete Minigame Automation**: Full cycle from mining to contribution
- **Multi-Altar Support**: Works with all 12 Guardian portals
- **Smart Mining System**: Mines 120 guardian fragments with giant remains portal detection
- **Rune Pouch Management**: Automatically fills and empties rune pouches
- **Portal Navigation**: Intelligent portal detection and altar access
- **Rift Contribution**: Powers up Great Guardian and deposits runes
- **Real-time XP Tracking**: Comprehensive XP rates and statistics
- **Game State Management**: Monitors game start/end with widget analysis

#### **Usage Instructions**
1. Start the script in DreamBot at the Guardians of the Rift area
2. Ensure you have:
   - 6+ uncharged cells in inventory
   - Access to the Guardians of the Rift minigame
   - Runecrafting level for desired runes
3. The script automatically handles all minigame mechanics

#### **Script Operation Flow**
- **Mining Phase**: Mines 120 guardian fragments from large remains
- **Crafting Phase**: Converts fragments to guardian essence at workbench
- **Portal Phase**: Enters active Guardian portal to runecrafting altar
- **Contribution Phase**: Powers up Great Guardian and deposits runes
- **Cycle Repeat**: Continues through complete minigame cycles

#### **Mine Navigation System**
- **Entry tile: (3633, 9503, 0)** - Where we walk to initially (OUTSIDE mine)
- **Entry rubble: (3634, 9503, 0)** - The rubble we click to enter mine
- **Mine interior: (3637, 9503, 0)** - Where we land after climbing down (INSIDE mine)
- **Exit rubble: (3636, 9503, 0)** - The rubble we click to exit mine

#### **Requirements**
- Runecrafting level for desired runes
- Access to Guardians of the Rift minigame
- 6+ uncharged cells for portal access
- Rune pouches (optional but recommended)

**Crafting Logic:**
- Script waits for ALL fragments to be converted to essence before moving to imbuing runes
- Prevents premature transition to imbuing runes during crafting process
- **When fragments = 0** → Move to imbuing runes (crafting complete, regardless of inventory status)

**Inventory Counting Method:**
- **DreamBot's `Inventory.count(itemID)` is the recommended method** for all inventory counting operations
- This method is the most efficient and reliable way to count items in the inventory
- **Usage**: `int count = Inventory.count(GUARDIAN_FRAGMENT);`
- This method counts items by their exact ID, which is faster and more accurate than string matching or widget reading

---

## 🛠️ Development Guide

### Development Workflow

#### Command Line (Recommended)
1. Edit scripts in your preferred editor
2. Build: `./build-simple.ps1`
3. Deploy: Copy JAR files from `scripts/` to DreamBot Scripts folder
4. Load and run in DreamBot client

#### IDE Development
1. Open project in IntelliJ IDEA, Eclipse, or NetBeans
2. Edit script classes in `src/main/java/com/dreambot/scripts/`
3. Extend `AbstractScript` class and implement required methods
4. Build using the PowerShell script: `./build-simple.ps1`
5. Copy compiled JAR from `scripts/` to DreamBot Scripts folder
6. Load and run in DreamBot client

### Contributing

We welcome contributions! Please follow these guidelines:

- **Branching**: Create a feature branch for your changes
- **Pull Requests**: Open a pull request to `main` with a clear description
- **Code Style**: Follow existing code style and structure
- **Dependencies**: If you add/update third-party JARs, commit them to `lib/`
- **Testing**: Test your scripts before submitting a PR

### Build Commands

- `./build-simple.ps1` - Build the project (simple Java compilation)

### File Descriptions

- `build-simple.ps1` - Simple PowerShell build script using direct Java compilation
- `setup.ps1` - Setup script for Windows users
- `.gitignore` - Git ignore patterns for Java projects

---

## 📚 API Reference

### DreamBot API Documentation
For the complete DreamBot API documentation, visit: https://dreambot.org/javadocs/overview-summary.html

### Common Import Packages

#### Banking
```java
import org.dreambot.api.methods.container.impl.bank.Bank;
import org.dreambot.api.methods.container.impl.Inventory;
```

#### Walking
```java
import org.dreambot.api.methods.walking.impl.Walking;
```

#### Combat
```java
import org.dreambot.api.methods.combat.Combat;
```

#### Skills
```java
import org.dreambot.api.methods.skills.Skill;
import org.dreambot.api.methods.skills.Skills;
```

#### Game Objects
```java
import org.dreambot.api.methods.interactive.GameObjects;
import org.dreambot.api.wrappers.interactive.GameObject;
```

#### Players
```java
import org.dreambot.api.methods.interactive.Players;
```

#### Areas and Maps
```java
import org.dreambot.api.methods.map.Area;
```

#### Utilities
```java
import org.dreambot.api.utilities.Logger;
import org.dreambot.api.utilities.Sleep;
```

#### Script Framework
```java
import org.dreambot.api.script.AbstractScript;
import org.dreambot.api.script.Category;
import org.dreambot.api.script.ScriptManifest;
```

#### Graphics and Overlays
```java
import java.awt.Graphics2D;
import java.awt.Color;
import java.awt.Font;
import java.awt.Rectangle;
```

#### Custom Mouse Movement
```java
import java.awt.Robot;
import java.awt.MouseInfo;
import java.awt.Point;
```

### Dependencies

- **org.json (JSON-java)**: Used for JSON parsing operations. Included in `lib/json-20240303.jar`
- **DreamBot Client**: Required for all DreamBot API functionality. Must be copied from DreamBot installation to `lib/client.jar`

---

## 📝 License

This project is for educational purposes. Please ensure compliance with Old School RuneScape's terms of service and DreamBot's terms of service when using these scripts.