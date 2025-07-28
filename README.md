# DreamBot Development Environment

This project contains a complete development environment for creating DreamBot scripts using Java.

---

## ⚠️ Important for New Contributors

- **`lib/client.jar` is NOT tracked in git:**
  - This file is proprietary to DreamBot and must be downloaded by each user from the official DreamBot client. It is listed in `.gitignore` to comply with DreamBot's terms of service and copyright.
  - If you do not have `lib/client.jar`, the build will fail. See setup instructions below.
- **Other JARs in `lib/` (e.g., `json-20240303.jar`) ARE tracked:**
  - These are third-party libraries required for the project. Do not delete them unless updating dependencies for everyone.
- **First-time setup:**
  - Windows users can run `setup.ps1` to automate copying `client.jar` and downloading the Gradle wrapper.

---

## Project Structure

```
DreamBotCursor/
├── src/                    # Source code directory
│   └── main/
│       └── java/          # Java source files
│           └── com/
│               └── dreambot/
│                   └── scripts/
│                       ├── TestScript.java  # Example script
│                       ├── F2PTinderboxCollecting.java  # F2P tinderbox collection script
│                       ├── WoodcuttingScript.java       # Woodcutting automation script
│                       ├── HelloWorld.java              # Basic hello world script
│                       └── GEDynamicAlcher.java         # High alchemy automation, GE integration, API-driven, item database
├── lib/                   # External libraries (DreamBot client.jar)
├── scripts/               # Compiled scripts output directory
├── .gitignore            # Git ignore file
├── build.gradle          # Gradle build configuration
├── gradle.properties     # Gradle properties
├── gradlew              # Gradle wrapper for Windows
├── gradlew.bat          # Gradle wrapper batch file
├── settings.gradle      # Gradle settings
└── README.md            # This file
```

## Prerequisites

- Java Development Kit (JDK) - Already installed ✅
- DreamBot client installed and launched at least once
- IDE (IntelliJ IDEA, Eclipse, or NetBeans) - Recommended: IntelliJ IDEA Community Edition

## Setup Instructions

### 1. Install DreamBot Client
- Download and install DreamBot from the official website
- Launch DreamBot at least once to generate the BotData folder
- **Copy `client.jar` from `C:\Users\[YOUR_USER]\DreamBot\BotData\` to the `lib/` folder**
  - You can do this manually, or run `setup.ps1` on Windows to automate it.

### 2. IDE Setup (IntelliJ IDEA Recommended)
- Download IntelliJ IDEA Community Edition
- Open this project in IntelliJ IDEA
- The project is already configured for manual build with the PowerShell script

### 3. Configure DreamBot Client Library
- Ensure `client.jar` is present in the `lib/` folder (see above)

### 4. Build and Run
- Use the provided PowerShell script to build your scripts
- Compiled scripts will be automatically placed in the `scripts/` folder
- Copy scripts from `scripts/` to `C:\Users\[YOUR_USER]\DreamBot\Scripts\`

## First-Time Setup Script (Windows)
- Run `setup.ps1` to:
  - Copy `client.jar` from your DreamBot installation to `lib/`
  - Check DreamBot and scripts folders

## .gitignore Rationale
- `lib/client.jar` is ignored to comply with DreamBot's terms and to avoid redistributing proprietary files.
- Other JARs in `lib/` are tracked so all contributors have the same dependencies.

## Contributing

We welcome contributions! Please follow these guidelines:

- **Branching:** Create a feature branch for your changes.
- **Pull Requests:** Open a pull request to `main` with a clear description of your changes.
- **Code Style:** Follow the existing code style and structure. Use descriptive comments and class/method names.
- **Dependencies:** If you add or update third-party JARs, commit them to `lib/` and update the README if needed.
- **Testing:** Test your scripts before submitting a PR.

---

## Development Workflow

### Command Line (Recommended)
1. Create new scripts: `./new-script.ps1 -Name "MyScript"`
2. Edit scripts in Cursor (or any text editor)
3. Build: `./build-simple.ps1`
4. Deploy: Copy JAR files from `scripts/` to `C:\Users\[YOUR_USER]\DreamBot\Scripts\`
5. Load and run in DreamBot client

### IDE Development
1. Open project in IntelliJ IDEA, Eclipse, or NetBeans
2. Create new script classes in `src/main/java/com/dreambot/scripts/`
3. Extend `AbstractScript` class and implement required methods
4. Build using the PowerShell script: `./build-simple.ps1`
5. Copy compiled JAR from `scripts/` to DreamBot Scripts folder
6. Load and run in DreamBot client

## Example Script

See `TestScript.java` for a basic example of a DreamBot script structure.

---

### New Script: GEDynamicAlcher.java
- **Purpose:** Automatically casts high alchemy on profitable items, manages supplies via the Grand Exchange, and integrates with an external API for item selection.
- **Features:**
  - Casts high alchemy on inventory items
  - Purchases nature runes and alchable items from the G.E. as needed
  - Moves the current item to the 13th inventory slot for easy alching
  - Connects to an external API for profitability data
  - Cycles through items, respecting G.E. buy limits
  - Tracks purchase history and buy limits over 4-hour periods

### Updated: GEDynamicAlcher.java
- **Purpose:** Automatically casts high alchemy on profitable items, manages supplies via the Grand Exchange, and uses a profit-based item selection system.
- **Features:**
  - Casts high alchemy on inventory items
  - Purchases nature runes and alchable items from the G.E. as needed
  - Moves the current item to the 13th inventory slot for easy alching
  - **Profit-Based Item Selection:** Starts at 500gp profit target, reduces by 50gp each cycle until 250gp minimum
  - Cycles through all items in database systematically, respecting G.E. buy limits
  - Tracks purchase history and buy limits over 4-hour periods
  - **Integrated Item Database:** Contains 40+ profitable alching items with high-alch values, buy limits, and profit potential
  - **Smart Order Management:** 
    - Places exactly 3 buy orders at a time
    - Waits 1 minute for items to buy, then alches if available
    - **Smart Cancellation:** Items that have started buying are given 3 rounds before cancellation
    - If no items after 1 minute, cancels orders and tries next items
    - Automatically reduces profit target when all items exhausted at current target
  - **Intelligent Item Selection:** Items sorted by profit potential (highest alch value first, then by remaining quantity)
  - **G.E. Check Timer:** Shows countdown until next G.E. check (every 3 minutes or when out of items)
  - **Advanced State Management:** 
    - `CHECK_EXISTING_ORDERS`: Cancels all existing G.E. orders before placing new ones
    - `GE_BUYING`: Places exactly 3 new buy offers using profit-based pricing
    - `ALCHING`: Casts high alchemy on available items
  - **Auto-Stop Logic:** Stops script and logs out when minimum profit target reached or all items exhausted
  - **Simplified Setup:** Manual price input only - no G.E. history checking or external APIs
  - **Accurate Cast Tracking:** Counts actual nature rune consumption instead of clicks for precise statistics
  - **Live Nature Rune Pricing:** Uses DreamBot's LivePrices API for real-time nature rune cost calculation
  - **Dynamic Item List Updates:** Automatically updates available items list when buy limits are reached
  - **Robust Purchase Tracking:** Handles multiple simultaneous order completions without missing purchases
  - **Accurate Buy Limit Management:** Correctly calculates remaining quantities based on all previous purchases from text file
  - **Intelligent Nature Rune Restocking:** Automatically purchases nature runes based on inventory needs, available cash, and G.E. slot availability
  - **Enhanced Order Management:** Properly cancels existing orders on startup and prevents infinite restock loops
  - **World-Based Slot Detection:** Uses world type to accurately determine G.E. slot availability (3 slots for F2P, 8 slots for members)
  - **Smart Nature Rune Restocking:** Automatically cancels one existing order to make room for nature rune purchases when all slots are occupied
  - **Comprehensive Item Collection:** Ensures all completed items are collected before placing new orders, including after cancellations
  - **State-Based Nature Rune Restocking:** Dedicated state for handling nature rune restocking with proper retry logic and cooldown management
  - **Improved G.E. Lifecycle Management:** State handler properly manages G.E. opening/closing to prevent stuck states
  - **Enhanced Collection Timing:** Keeps G.E. open after failed restock attempts to ensure all items are collected
  - **Optimized Nature Rune Restocking:** Reduced cooldown to 5 seconds and improved collection flow for faster restocking
  - **Fixed Cast Tracking & Profit Calculation:** Corrected negative cast display and improved profit calculation using actual purchase prices
  - **Enhanced Cast Tracking Reliability:** Improved timing for nature rune consumption detection and fixed session reset issues
  - **Inventory-Based Cast Tracking:** Switched from nature rune detection to inventory item counting for more reliable cast tracking
  - **Dynamic Item List Management:** Items are automatically added to the try list when orders are placed, ensuring natural cycling through all available items
  - **Real-Time Items Tried Tracking:** GUI displays items tried vs total available, with faster timing when items don't buy (20s vs 60s wait time)

---

## Build Commands

- `./build-simple.ps1` - Build the project (simple Java compilation)
- `./new-script.ps1 -Name "MyScript"` - Create new script template

## File Descriptions

- `build-simple.ps1` - Simple PowerShell build script using direct Java compilation
- `new-script.ps1` - Script generator for creating new DreamBot scripts
- `.gitignore` - Git ignore patterns for Java projects

## DreamBot API Reference

For the complete DreamBot API documentation, visit: https://dreambot.org/javadocs/overview-summary.html

### Common Import Packages

**Banking:**
```java
import org.dreambot.api.methods.container.impl.bank.Bank;
import org.dreambot.api.methods.container.impl.Inventory;
```

**Walking:**
```java
import org.dreambot.api.methods.walking.impl.Walking;
```

**Combat:**
```java
import org.dreambot.api.methods.combat.Combat;
```

**Skills:**
```java
import org.dreambot.api.methods.skills.Skill;
import org.dreambot.api.methods.skills.Skills;
```

**Game Objects:**
```java
import org.dreambot.api.methods.interactive.GameObjects;
import org.dreambot.api.wrappers.interactive.GameObject;
```

**Players:**
```java
import org.dreambot.api.methods.interactive.Players;
```

**Areas and Maps:**
```java
import org.dreambot.api.methods.map.Area;
```

**Utilities:**
```java
import org.dreambot.api.utilities.Logger;
import org.dreambot.api.utilities.Sleep;
```

**Script Framework:**
```java
import org.dreambot.api.script.AbstractScript;
import org.dreambot.api.script.Category;
import org.dreambot.api.script.ScriptManifest;
```

**Graphics and Overlays:**
```java
import java.awt.Graphics2D;
import java.awt.Color;
import java.awt.Font;
import java.awt.Rectangle;
```

**Custom Mouse Movement:**
```java
import java.awt.Robot;
import java.awt.MouseInfo;
import java.awt.Point;
``` 

## Dependencies

- org.json (JSON-java): Used for parsing OSRS Wiki price and mapping API responses. Download from https://github.com/stleary/JSON-java or add the jar to your lib/ directory. 