// GaurdiansOfTheRift.java
// This script automatically plays the Guardians of the Rift minigame for Runecrafting training.
// It follows a complete cycle:
// 1. Mine guardian fragments from guardian remains (125 fragments below RC 75, then 210)
// 2. Craft guardian essence at the workbench (fills inventory)
// 3. Enter active Guardian portal to runecrafting altar
// 4. Craft runes and Guardian elemental stones at altar
// 5. Exit altar area via portal
// 6. Contribute imbued runes to the Great Guardian
// 7. Place cell tiles and deposit runes
// 8. Track Runecrafting XP rates and statistics
//
// KEY OBJECTS:
// ============
// MINING:
// - Large guardian remains (ID: 43719) - Mine 125 fragments (below RC 75), then 210
// - Huge guardian remains (ID: 43720) - Mine 5x essence (portal mine)
// - Rubble (ID: 43724) - Mine entrance/exit navigation
//
// CRAFTING:
// - Workbench (ID: 43754) - Craft guardian essence from fragments
// - Deposit pool (ID: 43696) - Deposit runes after contributing
//
// GUARDIAN PORTALS (12 total):
// - Guardian of Air (ID: 43701) - Access to Air altar
// - Guardian of Water (ID: 43702) - Access to Water altar  
// - Guardian of Earth (ID: 43703) - Access to Earth altar
// - Guardian of Fire (ID: 43704) - Access to Fire altar
// - Guardian of Mind (ID: 43705) - Access to Mind altar
// - Guardian of Chaos (ID: 43706) - Access to Chaos altar
// - Guardian of Death (ID: 43707) - Access to Death altar
// - Guardian of Blood (ID: 43708) - Access to Blood altar
// - Guardian of Body (ID: 43709) - Access to Body altar
// - Guardian of Cosmic (ID: 43710) - Access to Cosmic altar
// - Guardian of Nature (ID: 43711) - Access to Nature altar
// - Guardian of Law (ID: 43712) - Access to Law altar
//
// CONTRIBUTION:
// - The Great Guardian (NPC: 3346) - Power-up with imbued runes
// - Cell tiles (ID: 43742) - Place cells to power up the Great Guardian
//
// Interacts with: DreamBot API, Guardians of the Rift minigame, Runecrafting altars, NPCs

package com.dreambot.scripts;

import org.dreambot.api.methods.Calculations;
import org.dreambot.api.methods.container.impl.Inventory;
import org.dreambot.api.methods.dialogues.Dialogues;
import org.dreambot.api.methods.magic.Magic;
import org.dreambot.api.methods.magic.Normal;
import org.dreambot.api.methods.settings.PlayerSettings;
import org.dreambot.api.methods.widget.Widgets;
import org.dreambot.api.methods.interactive.GameObjects;
import org.dreambot.api.methods.interactive.NPCs;
import org.dreambot.api.methods.interactive.Players;
import org.dreambot.api.methods.walking.impl.Walking;
import org.dreambot.api.methods.skills.Skill;
import org.dreambot.api.methods.skills.Skills;
import org.dreambot.api.script.AbstractScript;
import java.util.List;
import org.dreambot.api.script.Category;
import org.dreambot.api.script.ScriptManifest;
import org.dreambot.api.script.listener.ChatListener;
import org.dreambot.api.wrappers.widgets.message.Message;
import org.dreambot.api.utilities.Logger;
import org.dreambot.api.utilities.Sleep;
import org.dreambot.api.wrappers.interactive.GameObject;
import org.dreambot.api.wrappers.interactive.NPC;
import org.dreambot.api.wrappers.items.Item;
import org.dreambot.api.wrappers.widgets.WidgetChild;
import org.dreambot.api.methods.map.Tile;

import java.awt.*;
import javax.swing.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;


/**
 * Automatically plays the Guardians of the Rift minigame for Runecrafting training.
 * Features essence mining, rune crafting, rift contribution, and comprehensive XP tracking.
 * Manages inventory, minigame mechanics, and Runecrafting interface handling.
 *
 * @author 2d
 * @version 1.0
 */
@ScriptManifest(
    name = "Guardians of the Rift",
    description = "Automatically plays the Guardians of the Rift minigame for Runecrafting training. Features essence mining, rune crafting, rift contribution, and comprehensive XP tracking.",
    author = "2d",
    version = 1.0,
    category = Category.RUNECRAFTING
)
public class GaurdiansOfTheRift extends AbstractScript implements ChatListener {

    private volatile boolean started = false;
    private volatile boolean scriptRunning = false;
    private long startTime = 0;
    
    // Rune selection interface
    private boolean runeSelectionComplete = false;
    private String selectedRuneCategory = "";
    private int playerRunecraftingLevel = 0;
    private boolean showRuneSelectionInterface = true;
    private boolean runeSelectionDialogShown = false;
    
    // Item IDs for Guardians of the Rift
    private static final int GUARDIAN_FRAGMENT = 26878; // Guardian fragments from mining (Widget: 149, 0, 6)
    private static final int GUARDIAN_ESSENCE = 26879;  // Crafted guardian essence (Widget: 149, 0, 7)
    private static final int IMBUED_RUNE = 26852;       // Imbued runes from altars
    private static final int UNCHARGED_CELL = 26882;    // Uncharged cells (Widget: 149, 0, 4)
    private static final int CHARGED_CELL = 26883;      // Charged cells
    
    // Rune pouch IDs
    private static final int LARGE_POUCH = 5512;        // Large pouch (Widget: 149, 0, 0)
    private static final int MEDIUM_POUCH = 5510;       // Medium pouch (Widget: 149, 0, 1)
    private static final int SMALL_POUCH = 5509;        // Small pouch (Widget: 149, 0, 2)
    
    private static final int AIR_RUNE = 556;
    private static final int MIND_RUNE = 558;
    private static final int WATER_RUNE = 555;
    private static final int EARTH_RUNE = 557;
    private static final int FIRE_RUNE = 554;
    private static final int BODY_RUNE = 559;
    private static final int COSMIC_RUNE = 564;
    private static final int CHAOS_RUNE = 562;
    private static final int NATURE_RUNE = 561;
    private static final int LAW_RUNE = 563;
    private static final int DEATH_RUNE = 560;
    private static final int ASTRAL_RUNE = 9075;
    private static final int BLOOD_RUNE = 565;
    private static final int SOUL_RUNE = 566;
    private static final int WRATH_RUNE = 21880;
    
    // Rune category definitions
    public enum RuneCategory {
        ELEMENTAL("Elemental", "Air, Water, Earth, Fire", 1),
        CATALYTIC("Catalytic", "Mind, Body, Cosmic, Chaos, Nature, Law, Death, Blood", 2),
        COMBINATION("Combination", "Lava, Steam, Mist, Dust, Smoke, Mud (Elemental Altars)", 1);
        
        private final String name;
        private final String description;
        private final int minLevel;
        
        RuneCategory(String name, String description, int minLevel) {
            this.name = name;
            this.description = description;
            this.minLevel = minLevel;
        }
        
        public String getName() { return name; }
        public String getDescription() { return description; }
        public int getMinLevel() { return minLevel; }
        
        public boolean isAvailable(int playerLevel) {
            return playerLevel >= minLevel;
        }
    }
    
    // XP tracking
    private int startRunecraftingXp = 0;
    private int fragmentsMined = 0;
    private int essenceCrafted = 0;
    private int runesImbued = 0;
    private int riftsContributed = 0;
    private int gamesPlayed = 0;
    
    // Game flow tracking
    private static final int BASE_TARGET_FRAGMENTS = 130; // Base target fragments (fallback)
    private boolean inMine = false; // Track if we're in the mine area
    private boolean hasMinedThisGame = false; // Track if we've already mined for this game
    private boolean hasCheckedUnchargedCells = false; // Track if we've checked for uncharged cells at startup
    private boolean hasCheckedGuardianStones = false; // Track if we've checked for Guardian stones at startup
    
    // Method to get target fragments based on runecrafting level
    private int getTargetFragments() {
        int rcLevel = Skills.getRealLevel(Skill.RUNECRAFTING);
        int targetFragments;
        
        if (rcLevel < 75) {
            targetFragments = 125;
        } else {
            targetFragments = 210;
        }
        
        return targetFragments;
    }
    
    
    // ========================================================================
    // ALTAR SYSTEM - Runecrafting Altar Management
    // ========================================================================
    // This section handles all altar-related functionality including:
    // - Altar object caching and management
    // - Altar portal entry/exit
    // - Runecrafting at altars
    // - Altar area navigation
    
    // Altar object caching for altar areas
    private GameObject cachedAltar = null; // Cache the altar when we enter an altar area
    private boolean altarCacheValid = false; // Track if our altar cache is still valid
    
    // Altar portal caching for altar areas
    private GameObject cachedExitPortal = null; // Cache the exit portal when we enter an altar area
    private Tile cachedExitPortalLocation = null; // Cache the portal location for distance checking
    private boolean portalCacheValid = false; // Track if our portal cache is still valid
    
    
    // Guardians of the Rift states - Complete minigame cycle
    private enum ScriptState {
        // Rune selection state
        SELECTING_RUNE_TYPE,
        // Core cycle states
        CHECKING_INVENTORY,      // Check inventory and decide next action
        GETTING_UNCHARGED_CELLS, // Get uncharged cells from table if needed
        MINING_FRAGMENTS,        // Mine guardian fragments (125 below RC 75, then 210)
        CRAFTING_ESSENCE,        // Craft guardian essence at workbench

        MOVING_TO_ALTAR_GUARDIAN, // Move to and enter Guardian portal to runecrafting altar
        CONTRIBUTING_TO_RIFT,    // Contribute imbued runes to Great Guardian
        
        // Movement and navigation states
        ENTER_MINING_AREA,       // Enter mining area via rubble
        EXIT_MINING_AREA,        // Exit mining area via rubble
        MOVING_TO_ENTER_RUBBLE,  // Move to top rubble to enter mine
        MOVING_TO_EXIT_RUBBLE,   // Move to bottom rubble to exit mine
        WAITING_FOR_CLIMB_ANIMATION, // Wait for climb animation to complete
        
        // Altar and portal states
        AT_ALTAR,                // At runecrafting altar, craft runes
        EXITING_PORTAL,          // Exit altar area through portal
        WAITING_FOR_PORTAL_TRANSITION, // Wait for portal transition to complete
        
        // Game flow states
        WAITING_FOR_GAME_START, // Wait for game to start
        GAME_END_WARNING,        // Game ending soon, deposit materials
        GAME_ENDED,              // Game has ended, wait for next game
        PASSIVE_MINING,          // Passively watch fragment count increase
        CRAFTING_ESSENCE_WAIT,   // Wait for essence to be crafted
        REPAIRING_POUCHES,       // Repair degraded rune pouches using NPC Contact
        
        // Giant remains portal states (for huge guardian remains)
        CHECKING_GIANT_REMAINS_PORTAL,    // Check if giant remains portal is available
        MOVING_TO_GIANT_REMAINS_PORTAL,  // Move to the correct location to see giant remains portal
        ENTERING_GIANT_REMAINS_PORTAL,    // Enter giant remains portal for huge guardian remains
        MINING_HUGE_GUARDIAN_REMAINS,     // Mine huge guardian remains (5x essence)
        EXITING_GIANT_REMAINS_PORTAL,     // Exit giant remains portal when inventory full
        
        // Legacy states (kept for compatibility)
        POWERING_GUARDIAN,       // Legacy: Power-up The Great Guardian
        PLACING_CELL,            // Legacy: Place cell tile to power up
        CLICKING_CELL_TILE,      // Click cell tile to charge cells
        DEPOSITING_RUNES         // Legacy: Deposit runes at deposit pool
    }
    
    // Game object IDs for Guardians of the Rift
    private static final int LARGE_GUARDIAN_REMAINS_ID = 43719; // Large guardian remains for mining fragments
    private static final int HUGE_GUARDIAN_REMAINS_ID = 43720; // Huge guardian remains for mining 5x essence
    private static final int GUARDIAN_REMAINS_ID = 43789;       // Regular guardian remains
    private static final int RUBBLE_ID = 43726;                // Rubble for mine entrance/exit navigation
    private static final int ENTRY_RUBBLE_ID = 43724;          // Specific rubble for entering mine (Tile: 3634, 9503, 0)
    private static final int WORKBENCH_ID = 43754;             // Workbench for crafting essence
    
    // Portal Guardian IDs
    private static final int GUARDIAN_OF_AIR_ID = 43701;       // Guardian of Air
    private static final int GUARDIAN_OF_WATER_ID = 43702;      // Guardian of Water
    private static final int GUARDIAN_OF_EARTH_ID = 43703;     // Guardian of Earth
    private static final int GUARDIAN_OF_FIRE_ID = 43704;      // Guardian of Fire
    private static final int GUARDIAN_OF_MIND_ID = 43705;      // Guardian of Mind
    private static final int GUARDIAN_OF_CHAOS_ID = 43706;     // Guardian of Chaos
    private static final int GUARDIAN_OF_DEATH_ID = 43707;     // Guardian of Death
    private static final int GUARDIAN_OF_BLOOD_ID = 43708;     // Guardian of Blood
    private static final int GUARDIAN_OF_BODY_ID = 43709;      // Guardian of Body
    private static final int GUARDIAN_OF_COSMIC_ID = 43710;    // Guardian of Cosmic
    private static final int GUARDIAN_OF_NATURE_ID = 43711;    // Guardian of Nature
    private static final int GUARDIAN_OF_LAW_ID = 43712;      // Guardian of Law
    
    // NPC and contribution objects
    private static final int GREAT_GUARDIAN_NPC_ID = 3346;    // The Great Guardian NPC
    
    // Guardian coordinates for movement
    private static final int GUARDIAN_OF_AIR_X = 3617, GUARDIAN_OF_AIR_Y = 9494;
    private static final int GUARDIAN_OF_WATER_X = 3623, GUARDIAN_OF_WATER_Y = 9500;
    private static final int GUARDIAN_OF_EARTH_X = 3623, GUARDIAN_OF_EARTH_Y = 9505;
    private static final int GUARDIAN_OF_FIRE_X = 3617, GUARDIAN_OF_FIRE_Y = 9511;
    private static final int GUARDIAN_OF_MIND_X = 3612, GUARDIAN_OF_MIND_Y = 9494;
    private static final int GUARDIAN_OF_CHAOS_X = 3606, GUARDIAN_OF_CHAOS_Y = 9500;
    private static final int GUARDIAN_OF_DEATH_X = 3606, GUARDIAN_OF_DEATH_Y = 9505;
    private static final int GUARDIAN_OF_BLOOD_X = 3612, GUARDIAN_OF_BLOOD_Y = 9511;
    private static final int GUARDIAN_OF_BODY_X = 3608, GUARDIAN_OF_BODY_Y = 9496;
    private static final int GUARDIAN_OF_COSMIC_X = 3621, GUARDIAN_OF_COSMIC_Y = 9496;
    private static final int GUARDIAN_OF_NATURE_X = 3621, GUARDIAN_OF_NATURE_Y = 9509;
    private static final int GUARDIAN_OF_LAW_X = 3608, GUARDIAN_OF_LAW_Y = 9509;
    private static final int CELL_TILE_ID = 43742;            // Cell tiles for powering up
    private static final int DEPOSIT_POOL_ID = 43696;         // Deposit pool for runes
    private static final int UNCHARGED_CELLS_TABLE_ID = 43732; // Uncharged cells table (Tile: 3618, 9488, 0)
    
    // Portal system for mine with huge guardian remains
    private static final int GIANT_REMAINS_PORTAL_ENTRY_ID = 43729;    // Giant remains portal entry
    private static final int GIANT_REMAINS_PORTAL_EXIT_ID = 38044;     // Giant remains portal exit (Portal at 3593, 9503)
    private static final int GIANT_REMAINS_PORTAL_WIDGET_ID = 746;     // Widget for giant remains portal
    private static final int GIANT_REMAINS_PORTAL_WIDGET_CHILD = 27;   // Child 27 for giant remains portal
    private static final int GIANT_REMAINS_PORTAL_TEXTURE_ID = 4368;   // Texture ID for giant remains portal
    
    // Giant portal location detection widget
    private static final int GIANT_PORTAL_LOCATION_WIDGET_ID = 746;     // Widget 746, 28 for giant portal location
    private static final int GIANT_PORTAL_LOCATION_WIDGET_CHILD = 28;   // Child 28 for giant portal location text
    
    // Giant portal location coordinates (approximate tiles to see each giant portal)
    private static final int GIANT_PORTAL_EAST_X = 3625, GIANT_PORTAL_EAST_Y = 9498;       // East giant portal location
    private static final int GIANT_PORTAL_SE_X = 3622, GIANT_PORTAL_SE_Y = 9491;            // SE giant portal location  
    private static final int GIANT_PORTAL_S_X = 3614, GIANT_PORTAL_S_Y = 9487;             // South giant portal location
    private static final int GIANT_PORTAL_SW_X = 3608, GIANT_PORTAL_SW_Y = 9494;            // SW giant portal location
    
    // ================================================================================================
    // MINING AREAS - WE ONLY HAVE 2 MINING AREAS IN THIS SCRIPT
    // ================================================================================================
    
    // AREA 1: FRAGMENT MINING AREA - where you mine regular guardian remains for fragments (125 below RC 75, then 210)
    // CRITICAL: You're INSIDE the fragment mining area if:
    // - X >= 3637 (east boundary) AND X <= 3642 (west boundary) 
    // - Y >= 9500 AND Y <= 9513 (south to north boundary)
    private static final int FRAGMENT_MINING_AREA_START_X = 3637;        // East boundary - you're INSIDE if X >= 3637
    private static final int FRAGMENT_MINING_AREA_START_Y = 9500;      // South boundary - you're INSIDE if Y >= 9500
    private static final int FRAGMENT_MINING_AREA_END_X = 3642;        // West boundary - you're INSIDE if X <= 3642
    private static final int FRAGMENT_MINING_AREA_END_Y = 9513;        // North boundary - you're INSIDE if Y <= 9513
    
    // AREA 2: GIANT MINING AREA - where you mine huge guardian remains for essence (5x essence)
    // This is accessed through the giant portal and has different boundaries
    // CRITICAL: You're INSIDE the giant mining area if:
    // - X >= 3588 (east boundary) AND X <= 3593 (west boundary)
    // - Y >= 9497 AND Y <= 9514 (south to north boundary)
    private static final int GIANT_MINING_AREA_START_X = 3588;        // East boundary for giant mining area
    private static final int GIANT_MINING_AREA_START_Y = 9497;      // South boundary for giant mining area
    private static final int GIANT_MINING_AREA_END_X = 3593;        // West boundary for giant mining area
    private static final int GIANT_MINING_AREA_END_Y = 9514;        // North boundary for giant mining area
    private static final int EXIT_MINE_TILE_X = 3633;         // Exit mine tile X
    private static final int EXIT_MINE_TILE_Y = 9503;          // Exit mine tile Y - NOTE: This is OUTSIDE the mining area rectangle!
    
    // Specific rubble locations for consistent entry/exit
    // CRITICAL COORDINATES - DO NOT CHANGE WITHOUT UPDATING README
    // Top of mine tile: (3633, 9503, 0) - OUTSIDE the mine, where we start
    // Top rubble tile: (3634, 9503, 0) - The rubble we click to climb down into the mine
    // Bottom of mine tile: (3637, 9503, 0) - INSIDE the mine, where we land after climbing down
    // Bottom rubble tile: (3636, 9503, 0) - The rubble we click to climb back up out of the mine
    private static final int TOP_RUBBLE_X = 3634;             // Top rubble X coordinate (Entry rubble)
    private static final int TOP_RUBBLE_Y = 9503;             // Top rubble Y coordinate (Entry rubble)
    private static final int BOTTOM_RUBBLE_X = 3636;          // Bottom rubble X coordinate  
    private static final int BOTTOM_RUBBLE_Y = 9503;          // Bottom rubble Y coordinate
    
    // Widget IDs for Guardian detection
    private static final int ELEMENTAL_WIDGET_ID = 746;       // Widget 746, 20 - elemental runes
    private static final int CATALYTIC_WIDGET_ID = 746;       // Widget 746, 23 - catalytic runes
    private static final int ELEMENTAL_WIDGET_CHILD = 20;     // Child 20 for elemental
    
    // Game start detection widget
    private static final int GAME_START_WIDGET_ID = 746;      // Widget 746, 8 - game start indicator
    private static final int GAME_START_WIDGET_CHILD = 8;      // Child 8 for game start
    
    // Game end warning detection
    private static final int GAME_END_WARNING_SIZE = 158;     // Size 158x17 indicates game ending soon
    private static final int GAME_END_WARNING_TEXT_COLOR = 52448; // Text color 52448 for game end warning
    private static final int CATALYTIC_WIDGET_CHILD = 23;     // Child 23 for catalytic
    
    // Texture IDs for Guardian detection
    private static final int NULL_TEXTURE_ELEMENTAL = 4370;   // Null starting texture for elemental
    private static final int NULL_TEXTURE_CATALYTIC = 4369;  // Null starting texture for catalytic
    
    // Elemental rune texture IDs
    private static final int WATER_TEXTURE = 4355;
    private static final int EARTH_TEXTURE = 4356;
    private static final int FIRE_TEXTURE = 4357;
    private static final int AIR_TEXTURE = 4353;
    
    // Catalytic rune texture IDs
    private static final int COSMIC_TEXTURE = 4359;
    private static final int BLOOD_TEXTURE = 4364;
    private static final int CHAOS_TEXTURE = 4360;
    private static final int BODY_TEXTURE = 4358;
    private static final int NATURE_TEXTURE = 4361;
    private static final int MIND_TEXTURE = 4354;
    private static final int DEATH_TEXTURE = 4363;
    private static final int LAW_TEXTURE = 4362;
    
    // Runecrafting level requirements for each rune type
    private static final int AIR_RUNE_LEVEL = 1;
    private static final int WATER_RUNE_LEVEL = 5;
    private static final int EARTH_RUNE_LEVEL = 9;
    private static final int FIRE_RUNE_LEVEL = 14;
    private static final int MIND_RUNE_LEVEL = 13;
    private static final int BODY_RUNE_LEVEL = 20;
    private static final int COSMIC_RUNE_LEVEL = 27;
    private static final int CHAOS_RUNE_LEVEL = 35;
    private static final int NATURE_RUNE_LEVEL = 44;
    private static final int LAW_RUNE_LEVEL = 54;
    private static final int DEATH_RUNE_LEVEL = 65;
    private static final int BLOOD_RUNE_LEVEL = 77;
    
    // NPC Contact repair constants
    private static final int DEGRADED_LARGE_POUCH = 5513;              // Degraded large pouch ID
    private static final int DEGRADED_MEDIUM_POUCH = 5511;             // Degraded medium pouch ID
    private static final int NORMAL_LARGE_POUCH = 5512;                 // Normal large pouch ID
    private static final int NORMAL_MEDIUM_POUCH = 5510;               // Normal medium pouch ID
    private static final int NPC_CONTACT_SPELL_ID = 44;                // NPC Contact spell ID (Lunar spellbook)
    
    // Dialog widget IDs for NPC Contact
    private static final int DIALOG_WIDGET_ID = 75;                    // Dialog widget ID
    private static final int DIALOG_CHILD_ID = 15;                      // Dialog child ID
    private static final int CONTINUE_WIDGET_ID = 231;                  // Continue dialog widget ID
    private static final int CONTINUE_CHILD_ID = 5;                     // Continue dialog child ID
    private static final int CONTINUE_WIDGET_2_ID = 217;                // Additional continue dialog widget ID
    private static final int CONTINUE_WIDGET_2_CHILD_ID = 5;           // Additional continue dialog child ID
    private static final int REPAIR_OPTION_WIDGET_ID = 219;             // Repair option widget ID
    private static final int REPAIR_OPTION_CHILD_1 = 1;                // Repair option child 1
    private static final int REPAIR_OPTION_CHILD_2 = 2;               // Repair option child 2
    
    // Areas for navigation (placeholder - will be implemented when needed)
    // private static final Area GUARDIANS_AREA = new Area(3616, 9472, 3647, 9503); // Main Guardians area
    // private static final Area ESSENCE_MINE_AREA = new Area(3616, 9472, 3647, 9503); // Essence mine area
    // private static final Area RIFT_AREA = new Area(3616, 9472, 3647, 9503); // Rift area
    
    
    // Method to get Guardian coordinates by ID
    private Tile getGuardianCoordinates(int guardianId) {
        switch (guardianId) {
            case GUARDIAN_OF_AIR_ID:
                return new Tile(GUARDIAN_OF_AIR_X, GUARDIAN_OF_AIR_Y, 0);
            case GUARDIAN_OF_WATER_ID:
                return new Tile(GUARDIAN_OF_WATER_X, GUARDIAN_OF_WATER_Y, 0);
            case GUARDIAN_OF_EARTH_ID:
                return new Tile(GUARDIAN_OF_EARTH_X, GUARDIAN_OF_EARTH_Y, 0);
            case GUARDIAN_OF_FIRE_ID:
                return new Tile(GUARDIAN_OF_FIRE_X, GUARDIAN_OF_FIRE_Y, 0);
            case GUARDIAN_OF_MIND_ID:
                return new Tile(GUARDIAN_OF_MIND_X, GUARDIAN_OF_MIND_Y, 0);
            case GUARDIAN_OF_CHAOS_ID:
                return new Tile(GUARDIAN_OF_CHAOS_X, GUARDIAN_OF_CHAOS_Y, 0);
            case GUARDIAN_OF_DEATH_ID:
                return new Tile(GUARDIAN_OF_DEATH_X, GUARDIAN_OF_DEATH_Y, 0);
            case GUARDIAN_OF_BLOOD_ID:
                return new Tile(GUARDIAN_OF_BLOOD_X, GUARDIAN_OF_BLOOD_Y, 0);
            case GUARDIAN_OF_BODY_ID:
                return new Tile(GUARDIAN_OF_BODY_X, GUARDIAN_OF_BODY_Y, 0);
            case GUARDIAN_OF_COSMIC_ID:
                return new Tile(GUARDIAN_OF_COSMIC_X, GUARDIAN_OF_COSMIC_Y, 0);
            case GUARDIAN_OF_NATURE_ID:
                return new Tile(GUARDIAN_OF_NATURE_X, GUARDIAN_OF_NATURE_Y, 0);
            case GUARDIAN_OF_LAW_ID:
                return new Tile(GUARDIAN_OF_LAW_X, GUARDIAN_OF_LAW_Y, 0);
            default:
                return null;
        }
    }
    
    // Method to check widget for active Guardians and find the best one to use
    private int findActiveGuardian() {
        // First, try to find a guardian from the selected rune category
        if (!selectedRuneCategory.isEmpty()) {
            int categoryGuardianId = findGuardianFromCategory(selectedRuneCategory);
            if (categoryGuardianId != -1) {
                return categoryGuardianId;
            } else {
                // No guardians active
            }
        }
        
        // Check elemental widget (746, 20)
        WidgetChild elementalWidget = Widgets.getWidgetChild(ELEMENTAL_WIDGET_ID, ELEMENTAL_WIDGET_CHILD);
        if (elementalWidget != null && elementalWidget.isVisible()) {
            int textureId = elementalWidget.getTextureId();
            
            // Check if it's still null (waiting for active rune)
            if (textureId == NULL_TEXTURE_ELEMENTAL) {
                return -1;
            }
            
            int guardianId = getGuardianIdFromTexture(textureId, true);
            if (guardianId != -1) {
                // Check if player has the required level
                int requiredLevel = getGuardianLevelRequirement(guardianId);
                if (playerRunecraftingLevel >= requiredLevel) {
                return guardianId;
                } else {
                    // Level too low
                }
            }
        }
        
        // Check catalytic widget (746, 23)
        WidgetChild catalyticWidget = Widgets.getWidgetChild(CATALYTIC_WIDGET_ID, CATALYTIC_WIDGET_CHILD);
        if (catalyticWidget != null && catalyticWidget.isVisible()) {
            int textureId = catalyticWidget.getTextureId();
            
            // Check if it's still null (waiting for active rune)
            if (textureId == NULL_TEXTURE_CATALYTIC) {
                return -1;
            }
            
            int guardianId = getGuardianIdFromTexture(textureId, false);
            if (guardianId != -1) {
                // Check if player has the required level
                int requiredLevel = getGuardianLevelRequirement(guardianId);
                if (playerRunecraftingLevel >= requiredLevel) {
                return guardianId;
                } else {
                    // No valid guardians
                }
            }
        }
        
        // No active Guardian found that player can enter
        return -1;
    }
    
    // Helper method to find a guardian from a specific rune category
    private int findGuardianFromCategory(String categoryName) {
        if (categoryName.equalsIgnoreCase("Elemental")) {
            // Check elemental widget (746, 20)
            WidgetChild elementalWidget = Widgets.getWidgetChild(ELEMENTAL_WIDGET_ID, ELEMENTAL_WIDGET_CHILD);
            if (elementalWidget != null && elementalWidget.isVisible()) {
                int textureId = elementalWidget.getTextureId();
                if (textureId != NULL_TEXTURE_ELEMENTAL) {
                    int guardianId = getGuardianIdFromTexture(textureId, true);
                    if (guardianId != -1) {
                        // Check if player has the required level
                        int requiredLevel = getGuardianLevelRequirement(guardianId);
                        if (playerRunecraftingLevel >= requiredLevel) {
                            return guardianId;
                        } else {
                            // Level too low
                            return -1; // Skip this guardian, player level too low
                        }
                    }
                }
            }
        } else if (categoryName.equalsIgnoreCase("Catalytic")) {
            // Check catalytic widget (746, 23)
            WidgetChild catalyticWidget = Widgets.getWidgetChild(CATALYTIC_WIDGET_ID, CATALYTIC_WIDGET_CHILD);
            if (catalyticWidget != null && catalyticWidget.isVisible()) {
                int textureId = catalyticWidget.getTextureId();
                if (textureId != NULL_TEXTURE_CATALYTIC) {
                    int guardianId = getGuardianIdFromTexture(textureId, false);
                    if (guardianId != -1) {
                        // Check if player has the required level
                        int requiredLevel = getGuardianLevelRequirement(guardianId);
                        if (playerRunecraftingLevel >= requiredLevel) {
                            return guardianId;
                        } else {
                            Logger.warn("🎯 Guardian available but player level too low (" + playerRunecraftingLevel + " < " + requiredLevel + "), defaulting to other category...");
                            return -1; // Skip this guardian, player level too low
                        }
                    }
                }
            }
        } else if (categoryName.equalsIgnoreCase("Combination")) {
            // TODO: Combination runes (Lava, Steam, Mist, Dust, Smoke, Mud)
            // These are made in elemental altars using different methods
            // For now, fall back to elemental logic as placeholder
            // Combination runes selected
            WidgetChild elementalWidget = Widgets.getWidgetChild(ELEMENTAL_WIDGET_ID, ELEMENTAL_WIDGET_CHILD);
            if (elementalWidget != null && elementalWidget.isVisible()) {
                int textureId = elementalWidget.getTextureId();
                if (textureId != NULL_TEXTURE_ELEMENTAL) {
                    int guardianId = getGuardianIdFromTexture(textureId, true);
                    if (guardianId != -1) {
                        // Check if player has the required level
                        int requiredLevel = getGuardianLevelRequirement(guardianId);
                        if (playerRunecraftingLevel >= requiredLevel) {
                            return guardianId;
                        } else {
                            // Level too low
                            return -1; // Skip this guardian, player level too low
                        }
                    }
                }
            }
        }
        
        return -1;
    }
    
    
    // Helper method to click while walking - attempts to click target when within range
    private boolean clickWhileWalking(GameObject target, String action, int maxDistance) {
        if (target == null) return false;
        
        double distance = Players.getLocal().getTile().distance(target.getTile());
        
        // If we're within range, try to click
        if (distance <= maxDistance) {
            if (target.interact(action)) {
                return true;
            }
        }
        
        // If we're not close enough, keep walking
        if (distance > 2) {
            Walking.walk(target.getTile());
            Sleep.sleep(400, 500); // Reduce movement spam
        }
        
        return false;
    }
    
    // Helper method to get Guardian ID from texture ID
    private int getGuardianIdFromTexture(int textureId, boolean isElemental) {
        if (isElemental) {
            switch (textureId) {
                case WATER_TEXTURE: return GUARDIAN_OF_WATER_ID;
                case EARTH_TEXTURE: return GUARDIAN_OF_EARTH_ID;
                case FIRE_TEXTURE: return GUARDIAN_OF_FIRE_ID;
                case AIR_TEXTURE: return GUARDIAN_OF_AIR_ID;
                default: return -1; // No active Guardian
            }
        } else {
            switch (textureId) {
                case COSMIC_TEXTURE: return GUARDIAN_OF_COSMIC_ID;
                case BLOOD_TEXTURE: return GUARDIAN_OF_BLOOD_ID;
                case CHAOS_TEXTURE: return GUARDIAN_OF_CHAOS_ID;
                case BODY_TEXTURE: return GUARDIAN_OF_BODY_ID;
                case NATURE_TEXTURE: return GUARDIAN_OF_NATURE_ID;
                case MIND_TEXTURE: return GUARDIAN_OF_MIND_ID;
                case DEATH_TEXTURE: return GUARDIAN_OF_DEATH_ID;
                case LAW_TEXTURE: return GUARDIAN_OF_LAW_ID;
                default: return -1; // No active Guardian
            }
        }
    }
    
    
    /**
     * Cache the altar when we first enter an altar area
     * This prevents repeated GameObject searches
     */
    private void cacheAltarObject() {
        if (altarCacheValid && cachedAltar != null) {
            return; // Already cached
        }
        
        // Caching altar
        
        // Look for altar - only search once
        GameObject altar = GameObjects.closest(obj -> 
            obj != null && 
            obj.getName().toLowerCase().contains("altar") &&
            obj.hasAction("Craft-rune")
        );
        
        if (altar != null) {
            cachedAltar = altar;
            altarCacheValid = true;
            // Altar cached
        } else {
            // No altar found
            altarCacheValid = false;
        }
    }
    
    /**
     * Clear the altar cache when we leave altar areas
     */
    private void clearAltarObjectCache() {
        cachedAltar = null;
        altarCacheValid = false;
        // Cleared cache
    }
    
    /**
     * Cache the exit portal when we first enter an altar area
     * This prevents repeated GameObject searches
     */
    private void cacheAltarExitPortal() {
        if (portalCacheValid && cachedExitPortal != null) {
            return; // Already cached
        }
        
        // Caching exit portal
        
        // Look for portal within 3 tiles of current position (we should be right next to it)
        Tile currentTile = Players.getLocal().getTile();
        GameObject portal = GameObjects.closest(obj -> 
            obj != null && 
            obj.getName().equals("Portal") &&
            obj.hasAction("Use") &&
            obj.distance(currentTile) <= 3 // Search within 3 tiles
        );
        
        if (portal != null) {
            cachedExitPortal = portal;
            cachedExitPortalLocation = portal.getTile(); // Cache the location too
            portalCacheValid = true;
            // Successfully cached exit portal
        } else {
            // No exit portal found
            portalCacheValid = false;
        }
    }
    
    /**
     * Clear the portal cache when we leave altar areas
     */
    private void clearAltarPortalCache() {
        cachedExitPortal = null;
        cachedExitPortalLocation = null;
        portalCacheValid = false;
        // Cleared portal cache
    }
    
    // ========================================================================
    // ALTAR HANDLER METHODS - Runecrafting Altar State Management
    // ========================================================================
    // This section contains all the handler methods for altar-related states:
    // - handleMovingToAltar() - Legacy method for moving to altar
    // - handleAtAltar() - Main altar runecrafting logic
    // - handleExitingAltarPortal() - Exit altar area through portal
    // - handleWaitingForAltarPortalTransition() - Wait for portal transition
    
    
    /**
     * Main altar runecrafting logic - handles runecrafting at altars
     */
    private int handleAtAltar() {
        // Check if we're still in the main area (within 100 tiles of center tile)
        int currentX = Players.getLocal().getTile().getX();
        int currentY = Players.getLocal().getTile().getY();
        int centerX = 3618;
        int centerY = 9502;
        
        double distance = Math.sqrt(Math.pow(currentX - centerX, 2) + Math.pow(currentY - centerY, 2));
        
        if (distance <= 100) {
            // Still in main area after clicking Guardian
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        // Cache the altar and exit portal when we first arrive at an altar
        cacheAltarObject();
        cacheAltarExitPortal();
        
        // Check if we have essence in inventory to runecraft with
        int essenceCount = Inventory.count(GUARDIAN_ESSENCE);
        
        if (essenceCount > 0) {
            // We have essence, try to runecraft
            
            // Use cached altar if available, otherwise try to find one
            GameObject altar = cachedAltar;
            
            // If we don't have a cached altar, try to find one
            if (altar == null || !altarCacheValid) {
                // No cached altar, searching for altar
                altar = GameObjects.closest(obj -> 
                    obj != null && 
                    obj.getName().toLowerCase().contains("altar") &&
                    obj.hasAction("Craft-rune")
                );
                
                if (altar != null) {
                    // Cache it for next time
                    cachedAltar = altar;
                    altarCacheValid = true;
                    Logger.info("Found and cached altar: " + altar.getName() + " (ID: " + altar.getID() + ")");
                }
            } else {
                // Using cached altar
            }
            
            if (altar != null) {
                if (clickWhileWalking(altar, "Craft-rune", 10)) {
                    Sleep.sleep(10, 20);
                    currentState = ScriptState.AT_ALTAR; // Stay in altar state to check again
                    return 100;
                }
            } else {
                Logger.warn("Runecrafting altar not found! Make sure you're at the altar area");
                return 200;
            }
        } else {
            // No essence in inventory, check if we can empty pouches
            boolean hasFullPouches = !isPouchEmpty(0) || !isPouchEmpty(1) || !isPouchEmpty(2);
            
            if (hasFullPouches) {
                currentState = emptyRunePouches();
                return 100;
            } else {
                currentState = ScriptState.EXITING_PORTAL;
                return 100;
            }
        }
        
        return 100;
    }
    
    
    /**
     * Detect portal location from widget text and return the target tile
     * Returns null if location cannot be determined
     */
    private Tile getGiantPortalLocation() {
        try {
            WidgetChild locationWidget = Widgets.getWidgetChild(GIANT_PORTAL_LOCATION_WIDGET_ID, GIANT_PORTAL_LOCATION_WIDGET_CHILD);
            Logger.info("🔍 WIDGET DEBUG: Widget exists: " + (locationWidget != null) + ", Visible: " + (locationWidget != null && locationWidget.isVisible()));
            
            if (locationWidget != null && locationWidget.isVisible()) {
                String locationText = locationWidget.getText();
                Logger.info("🔍 WIDGET TEXT: " + locationText);
                if (locationText != null) {
                    Logger.info("Portal location widget text: " + locationText);
                    
                    // Parse the location from text (e.g., "SW - 0:16", "E - 0:16", etc.)
                    if (locationText.contains("SW")) {
                        Logger.info("Portal detected at SW location");
                        return new Tile(GIANT_PORTAL_SW_X, GIANT_PORTAL_SW_Y, 0);
                    } else if (locationText.contains("S ")) {
                        Logger.info("Portal detected at S location");
                        return new Tile(GIANT_PORTAL_S_X, GIANT_PORTAL_S_Y, 0);
                    } else if (locationText.contains("SE")) {
                        Logger.info("Portal detected at SE location");
                        return new Tile(GIANT_PORTAL_SE_X, GIANT_PORTAL_SE_Y, 0);
                    } else if (locationText.contains("E ")) {
                        Logger.info("Portal detected at E location");
                        return new Tile(GIANT_PORTAL_EAST_X, GIANT_PORTAL_EAST_Y, 0);
                    }
                }
            }
        } catch (Exception e) {
            Logger.warn("Error reading portal location widget: " + e.getMessage());
        }
        
        // Default to East location if we can't determine
        Logger.warn("Could not determine portal location, defaulting to East");
        return new Tile(GIANT_PORTAL_EAST_X, GIANT_PORTAL_EAST_Y, 0);
    }
    
    private ScriptState currentState = ScriptState.CHECKING_INVENTORY;
    
    // Movement attempt counters
    private java.util.Map<String, Integer> movingToGiantPortalAttempts = new java.util.HashMap<>();
    
    // Helper method to check if player is in mining area
    private boolean isInMiningArea() {
        Tile currentTile = Players.getLocal().getTile();
        int playerX = currentTile.getX();
        int playerY = currentTile.getY();
        
        // Check if player is within FRAGMENT mining area boundaries
        // INSIDE if: X >= 3637 (east boundary) AND X <= 3642 (west boundary) AND Y >= 9500 (south) AND Y <= 9513 (north)
        // The FRAGMENT mining area spans from X=3637 (east) to X=3642 (west) and Y=9500 (south) to Y=9513 (north)
        boolean inMiningArea = playerX >= FRAGMENT_MINING_AREA_START_X && playerX <= FRAGMENT_MINING_AREA_END_X &&
               playerY >= FRAGMENT_MINING_AREA_START_Y && playerY <= FRAGMENT_MINING_AREA_END_Y;
        
        return inMiningArea;
    }
    
    // Helper method to determine if we should get uncharged cells
    private boolean shouldGetUnchargedCells() {
        // Get uncharged cells only when:
        // 1. Game has ended (before next game starts)
        // 2. Before game starts (if we don't have enough)
        // 3. When we have more than target fragments in inventory
        
        int fragmentCount = Inventory.count(GUARDIAN_FRAGMENT);
        int unchargedCellCount = Inventory.count(UNCHARGED_CELL);
        
        // Check if game has ended - using text color 16711680 (red) for ended state
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        boolean gameEnded = (gameStartWidget != null && gameStartWidget.isVisible() && gameStartWidget.getTextColor() == 16711680);
        
        // Check if game hasn't started yet - widget not visible or text color not started (16439114)
        boolean gameNotStarted = (gameStartWidget == null || !gameStartWidget.isVisible() || 
                               (gameStartWidget.isVisible() && gameStartWidget.getTextColor() != 16439114));
        
        // Check if we have more than target fragments
        int targetFragments = getTargetFragments();
        boolean hasExcessFragments = fragmentCount > targetFragments;
        
        // ALWAYS need to have at least 6 uncharged cells before mining
        // Get them if game ended, game not started, or we have excess fragments AND we have less than 6
        boolean shouldGet = (gameEnded || gameNotStarted || hasExcessFragments) && unchargedCellCount < 10;
        
        if (shouldGet) {
            String reason = gameEnded ? "game ended" : 
                           gameNotStarted ? "game not started" : 
                           "excess fragments (" + fragmentCount + ")";
            Logger.info("Should get uncharged cells - " + reason + " and only have " + unchargedCellCount + "/10");
        }
        
        return shouldGet;
    }
    
    // Helper method to check if player is in giant portal area
    private boolean isInGiantPortalArea(Tile tile) {
        int x = tile.getX();
        int y = tile.getY();
        int z = tile.getZ();

        // Check if player is in GIANT MINING AREA (huge guardian remains)
        // This uses the same boundaries as our GIANT_MINING_AREA constants
        boolean inArea = x >= GIANT_MINING_AREA_START_X && x <= GIANT_MINING_AREA_END_X && 
                        y >= GIANT_MINING_AREA_START_Y && y <= GIANT_MINING_AREA_END_Y && z == 0;
        
        return inArea;
    }
    
    
    // Pouch repair detection - simple chat message detection
    private boolean pouchNeedsRepair = false;
    private long lastRepairAttemptTime = 0;
    private static final long REPAIR_ATTEMPT_COOLDOWN = 5000; // 5 seconds between repair attempts
    
    // Inner class to track pouch performance over a game cycle
    private static class PouchPerformance {
        public int totalChecks = 0;
        public int maxCapacityReached = 0;
        public int expectedCapacity = 0;
        public boolean needsRepair = false;
        
        public PouchPerformance(int expectedCapacity) {
            this.expectedCapacity = expectedCapacity;
        }
        
        public void recordCheck(int currentCapacity) {
            totalChecks++;
            if (currentCapacity > maxCapacityReached) {
                maxCapacityReached = currentCapacity;
            }
            // Update repair status - needs repair if never reached full capacity
            needsRepair = (maxCapacityReached < expectedCapacity);
            
            // If pouch reached full capacity, it's working properly - reset repair status
            if (currentCapacity >= expectedCapacity) {
                needsRepair = false;
            }
        }
        
        public double getFillPercentage() {
            if (expectedCapacity == 0) return 0.0;
            return (double) maxCapacityReached / expectedCapacity * 100.0;
        }
    }
    private static final int SMALL_POUCH_CAPACITY = 3;    // Small pouch capacity
    private static final int MEDIUM_POUCH_CAPACITY = 6;   // Medium pouch capacity  
    private static final int LARGE_POUCH_CAPACITY = 9;    // Large pouch capacity
    private static final int GIANT_POUCH_CAPACITY = 12;   // Giant pouch capacity
    // Colossal pouch capacity varies by Runecrafting level:
    // Level 25 = 8 essence, Level 50 = 16 essence, Level 75 = 27 essence, Level 85+ = 40 essence
    
    // Helper method to get expected capacity for a pouch type
    private int getExpectedPouchCapacity(String pouchName) {
        if (pouchName.contains("small")) return SMALL_POUCH_CAPACITY;
        if (pouchName.contains("medium")) return MEDIUM_POUCH_CAPACITY;
        if (pouchName.contains("large")) return LARGE_POUCH_CAPACITY;
        if (pouchName.contains("giant")) return GIANT_POUCH_CAPACITY;
        if (pouchName.contains("colossal")) {
            // Colossal pouch capacity based on Runecrafting level
            int runecraftingLevel = Skills.getRealLevel(Skill.RUNECRAFTING);
            if (runecraftingLevel >= 85) return 40;
            if (runecraftingLevel >= 75) return 27;
            if (runecraftingLevel >= 50) return 16;
            if (runecraftingLevel >= 25) return 8;
            return 8; // Default for levels below 25
        }
        return 0; // Unknown pouch type
    }
    

    // Simple method to check if pouches need repair based on chat message detection
    private boolean hasDegradedPouches() {
        Logger.info("🔧 REPAIR CHECK: pouchNeedsRepair = " + pouchNeedsRepair);
        return pouchNeedsRepair;
    }
    
    // Method to reset pouch repair flag (call after successful repair)
    private void resetPouchRepairFlag() {
        Logger.info("🔧 REPAIR RESET: Clearing pouch repair flag after successful repair");
        pouchNeedsRepair = false;
    }
    
    // Method to manually reset pouch repair flag (for debugging)
    private void forceResetPouchRepairFlag() {
        Logger.info("🔧 FORCE RESET: Manually clearing pouch repair flag");
        pouchNeedsRepair = false;
    }
    
    // Method to check pouch performance without cooldown restriction (for repair process)
    private boolean checkPouchPerformanceWithoutCooldown() {
        return pouchNeedsRepair;
    }
    
    // Method to reset pouch repair flag (call at start of new game) - DON'T reset repair flag here
    private void resetPouchPerformanceTracking() {
        Logger.info("🔧 PERFORMANCE RESET: Starting fresh pouch repair tracking for new game");
        // Don't reset pouchNeedsRepair here - only reset after actual repair dialog
    }
    
    // Method to reset pouch repair flag after successful repair verification
    private void resetPerformanceTrackingAfterRepair() {
        Logger.info("🔧 REPAIR VERIFICATION: Resetting pouch repair flag after confirmed repair");
        pouchNeedsRepair = false;
    }
    

    
    
    
    // Helper method to get fragment count from inventory widget
    
    /**
     * Check if a rune pouch is empty or full based on widget actions
     * 
     * CRITICAL POUCH DETECTION LOGIC:
     * - Both "Empty" and "Fill" actions are ALWAYS present on pouches
     * - The ORDER of actions indicates the pouch state:
     *   * When EMPTY: "Fill" is the FIRST action (index 1)
     *   * When FULL: "Empty" is the FIRST action (index 1)
     * 
     * Returns true if the pouch is empty, false if full
     */
    private boolean isPouchEmpty(int pouchWidgetChild) {
        try {
            WidgetChild pouchWidget = Widgets.getWidgetChild(149, 0, pouchWidgetChild);
            if (pouchWidget != null && pouchWidget.isVisible()) {
                String[] actions = pouchWidget.getActions();
                if (actions != null && actions.length >= 2) {
                    // Debug: Log all available actions (only when debugging)
                    // StringBuilder actionList = new StringBuilder();
                    // for (int i = 0; i < actions.length; i++) {
                    //     if (actions[i] != null) {
                    //         actionList.append("[").append(i).append("]=").append(actions[i]).append(" ");
                    //     }
                    // }
                    // Logger.info("🔍 POUCH ACTIONS (slot " + pouchWidgetChild + "): " + actionList.toString());
                    
                    // Check the order of actions - first action indicates pouch state
                    if (actions.length >= 2) {
                        String firstAction = actions[1]; // First action is usually at index 1
                        if ("Fill".equals(firstAction)) {
                            // Logger.info("🔍 POUCH EMPTY: 'Fill' is first action - pouch is empty");
                            return true; // Pouch is empty
                        } else if ("Empty".equals(firstAction)) {
                            // Logger.info("🔍 POUCH FULL: 'Empty' is first action - pouch is full");
                            return false; // Pouch is full
                        }
                    }
                    
                    // Fallback: if we can't determine from position, check if "Fill" comes before "Empty"
                    int fillIndex = -1;
                    int emptyIndex = -1;
                    for (int i = 0; i < actions.length; i++) {
                        if ("Fill".equals(actions[i])) {
                            fillIndex = i;
                        } else if ("Empty".equals(actions[i])) {
                            emptyIndex = i;
                        }
                    }
                    
                    if (fillIndex != -1 && emptyIndex != -1) {
                        if (fillIndex < emptyIndex) {
                            Logger.info("🔍 POUCH EMPTY: 'Fill' comes before 'Empty' - pouch is empty");
                            return true;
                        } else {
                            Logger.info("🔍 POUCH FULL: 'Empty' comes before 'Fill' - pouch is full");
                            return false;
                        }
                    }
                    
                    // Default fallback
                    Logger.info("🔍 POUCH UNKNOWN: Cannot determine pouch state, assuming empty");
                    return true;
                }
            }
        } catch (Exception e) {
            Logger.warn("Error reading pouch widget: " + e.getMessage());
        }
        return false;
    }
    
    /**
     * Initialize pouch cache by scanning inventory once at startup
     */
    private void initializePouchCache() {
        if (pouchCacheInitialized) {
            return; // Already initialized
        }
        
        Logger.info("Scanning inventory for pouches...");
        cachedPouchSlots.clear();
        
        // Use Inventory API to find pouches (more reliable than widgets)
        for (int i = 0; i < 28; i++) {
            try {
                org.dreambot.api.wrappers.items.Item item = Inventory.getItemInSlot(i);
                if (item != null) {
                    String itemName = item.getName().toLowerCase();
                    
                    // Check if it's any type of runecrafting pouch
                    if (itemName.contains("pouch") && 
                        (itemName.contains("small") || itemName.contains("medium") || 
                         itemName.contains("large") || itemName.contains("giant") || 
                         itemName.contains("colossal"))) {
                        cachedPouchSlots.add(i);
                        Logger.info("Found pouch in slot " + i + ": " + item.getName());
                    }
                }
            } catch (Exception e) {
                // Slot error, continue
            }
        }
        
        pouchCacheInitialized = true;
        Logger.info("Pouch cache initialized: Found " + cachedPouchSlots.size() + " pouches");
    }
    
    /**
     * Get cached pouch slots (much faster than scanning every time)
     */
    private java.util.List<Integer> getCachedPouchSlots() {
        if (!pouchCacheInitialized) {
            initializePouchCache();
        }
        return new java.util.ArrayList<>(cachedPouchSlots);
    }
    
    /**
     * Get pouch type from widget text
     */
    private String getPouchType(int slot) {
        try {
            WidgetChild pouchWidget = Widgets.getWidgetChild(149, 0, slot);
            if (pouchWidget != null && pouchWidget.isVisible()) {
                String pouchText = pouchWidget.getText();
                if (pouchText != null) {
                    String lowerText = pouchText.toLowerCase();
                    if (lowerText.contains("small")) return "Small pouch";
                    if (lowerText.contains("medium")) return "Medium pouch";
                    if (lowerText.contains("large")) return "Large pouch";
                    if (lowerText.contains("giant")) return "Giant pouch";
                    if (lowerText.contains("colossal")) return "Colossal pouch";
                }
            }
        } catch (Exception e) {
            Logger.warn("Error reading pouch type from slot " + slot + ": " + e.getMessage());
        }
        return "Unknown pouch";
    }
    
    /**
     * Helper method to interact with a rune pouch widget
     */
    private boolean interactWithPouchWidget(int widgetSlot, String action) {
        try {
            WidgetChild pouchWidget = Widgets.getWidgetChild(149, 0, widgetSlot);
            if (pouchWidget != null && pouchWidget.isVisible()) {
                String[] actions = pouchWidget.getActions();
                if (actions != null) {
                    // Find the specific action index to avoid clicking wrong action
                    for (int i = 0; i < actions.length; i++) {
                        if (action.equals(actions[i])) {
                            Logger.info("Clicking " + action + " on pouch widget slot " + widgetSlot);
                            // Use the specific action index to ensure correct action
                            return pouchWidget.interact(actions[i]);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Logger.warn("Error interacting with pouch widget: " + e.getMessage());
        }
        return false;
    }
    
    /**
     * Helper method to directly empty a pouch (more reliable)
     */
    private boolean emptyPouchDirectly(int widgetSlot) {
        try {
            WidgetChild pouchWidget = Widgets.getWidgetChild(149, 0, widgetSlot);
            if (pouchWidget != null && pouchWidget.isVisible()) {
                String[] actions = pouchWidget.getActions();
                if (actions != null) {
                    // Look for "Empty" action specifically
                    for (int i = 0; i < actions.length; i++) {
                        if ("Empty".equals(actions[i])) {
                            Logger.info("Directly emptying pouch in slot " + widgetSlot);
                            return pouchWidget.interact(actions[i]);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Logger.warn("Error directly emptying pouch: " + e.getMessage());
        }
        return false;
    }
    
    /**
     * Helper method to directly fill a pouch (more reliable)
     */
    private boolean fillPouchDirectly(int widgetSlot) {
        try {
            WidgetChild pouchWidget = Widgets.getWidgetChild(149, 0, widgetSlot);
            if (pouchWidget != null && pouchWidget.isVisible()) {
                String[] actions = pouchWidget.getActions();
                if (actions != null) {
                    // Look for "Fill" action specifically
                    for (int i = 0; i < actions.length; i++) {
                        if ("Fill".equals(actions[i])) {
                            // Directly filling pouch
                            return pouchWidget.interact(actions[i]);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Logger.warn("Error directly filling pouch: " + e.getMessage());
        }
        return false;
    }

    @Override
    public void onStart() {
        // Script started
        startTime = System.currentTimeMillis();
        
        // Initialize counters
        fragmentsMined = 0;
        essenceCrafted = 0;
        runesImbued = 0;
        riftsContributed = 0;
        gamesPlayed = 0;
        
        // Clear altar and portal cache on startup
        clearAltarObjectCache();
        clearAltarPortalCache();
        
        // Initialize XP tracking
        startRunecraftingXp = Skills.getExperience(Skill.RUNECRAFTING);
        // Starting XP tracking
        
        // Debug: Check initial repair flag state
        Logger.info("🔧 STARTUP DEBUG: Initial pouchNeedsRepair = " + pouchNeedsRepair);
        if (pouchNeedsRepair) {
            Logger.info("🔧 STARTUP DEBUG: Repair flag is TRUE at startup - pouches may need repair");
            // Don't reset here - let it persist until actual repair
        }
        
        // Get player's runecrafting level
        playerRunecraftingLevel = Skills.getRealLevel(Skill.RUNECRAFTING);
        // Player level tracked
        
        // Show rune selection GUI on Swing thread
        // Displaying GUI
        SwingUtilities.invokeLater(() -> {
            RuneSelectionGUI gui = new RuneSelectionGUI(playerRunecraftingLevel);
            gui.setVisible(true);
        });
        
        // Wait for user to make a selection (with timeout of 60 seconds)
        long startWaitTime = System.currentTimeMillis();
        RuneSelectionGUI gui = null;
        while ((System.currentTimeMillis() - startWaitTime) < 60000) {
            // Check if any JFrame with our GUI exists and is not visible
            for (java.awt.Window window : java.awt.Window.getWindows()) {
                if (window instanceof RuneSelectionGUI) {
                    RuneSelectionGUI foundGui = (RuneSelectionGUI) window;
                    if (foundGui.isConfirmed()) {
                        gui = foundGui;
                        break;
                    }
                }
            }
            
            if (gui != null && gui.isConfirmed()) {
                break;
            }
            
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        
        // Get selected rune category
        if (gui != null && gui.isConfirmed()) {
            selectedRuneCategory = gui.getSelectedRune();
            // User selected rune category
        } else {
            selectedRuneCategory = "Catalytic"; // Default fallback
            // Using default category
        }
        
        runeSelectionComplete = true;
        
                // Initialize pouch cache at startup
                initializePouchCache();
                
                // Check if we're already in the mining area with less than target fragments
                if (isInMiningArea()) {
                    int currentFragments = Inventory.count(GUARDIAN_FRAGMENT);
                    int targetFragments = getTargetFragments();
                    if (currentFragments < targetFragments) {
                        // Already in mining area
                        currentState = ScriptState.MINING_FRAGMENTS;
        started = true;
        scriptRunning = true;
                        return;
                    } else {
                        // Continuing with normal flow
                    }
                }
        
        // Start with rune selection
        currentState = ScriptState.SELECTING_RUNE_TYPE;
        started = true;
        scriptRunning = true;
        // Starting script
    }


    @Override
    public int onLoop() {
        if (!started || !scriptRunning) {
            return 100;
        }

        // Debug current state - only log for giant portal, pouch repair, and deposit runes states
        if (currentState == ScriptState.CHECKING_GIANT_REMAINS_PORTAL || 
            currentState == ScriptState.MOVING_TO_GIANT_REMAINS_PORTAL ||
            currentState == ScriptState.ENTERING_GIANT_REMAINS_PORTAL ||
            currentState == ScriptState.MINING_HUGE_GUARDIAN_REMAINS ||
            currentState == ScriptState.EXITING_GIANT_REMAINS_PORTAL ||
            currentState == ScriptState.REPAIRING_POUCHES ||
            currentState == ScriptState.DEPOSITING_RUNES) {
        }

        switch (currentState) {
            case SELECTING_RUNE_TYPE:
                return handleRuneSelection();
            case CHECKING_INVENTORY:
                return handleCheckingInventory();
            case GETTING_UNCHARGED_CELLS:
                return handleGettingUnchargedCells();
            case MINING_FRAGMENTS:
                return handleMiningFragments();
            case CRAFTING_ESSENCE:
                return handleCraftingEssence();
            case MOVING_TO_ALTAR_GUARDIAN:
                return handleImbuingRunes();
            case CONTRIBUTING_TO_RIFT:
                return handleContributingToRift();
            case AT_ALTAR:
                return handleAtAltar();
            case EXITING_PORTAL:
                return handleExitingAltarPortal();
            case WAITING_FOR_PORTAL_TRANSITION:
                return handleWaitingForAltarPortalTransition();
            case POWERING_GUARDIAN:
                return handlePoweringGuardian();
            case PLACING_CELL:
                return handlePlacingCell();
            case CLICKING_CELL_TILE:
                return handleClickingCellTile();
            case DEPOSITING_RUNES:
                return handleDepositingRunes();
            case CHECKING_GIANT_REMAINS_PORTAL:
                return handleCheckingGiantRemainsPortal();
            case MOVING_TO_GIANT_REMAINS_PORTAL:
                return handleMovingToGiantRemainsPortal();
            case ENTERING_GIANT_REMAINS_PORTAL:
                return handleEnteringGiantRemainsPortal();
            case MINING_HUGE_GUARDIAN_REMAINS:
                return handleMiningHugeGuardianRemains();
            case EXITING_GIANT_REMAINS_PORTAL:
                return handleExitingGiantRemainsPortal();
            case WAITING_FOR_GAME_START:
                return handleWaitingForGameStart();
            case GAME_END_WARNING:
                return handleGameEndWarning();
            case GAME_ENDED:
                return handleGameEnded();
            case MOVING_TO_ENTER_RUBBLE:
                return handleMovingToEnterRubble();
            case MOVING_TO_EXIT_RUBBLE:
                return handleMovingToExitRubble();
            case WAITING_FOR_CLIMB_ANIMATION:
                return handleWaitingForClimbAnimation();
            case ENTER_MINING_AREA:
                return handleEnterMiningArea();
            case EXIT_MINING_AREA:
                return handleExitMiningArea();
            case PASSIVE_MINING:
                return handlePassiveMining();
            case CRAFTING_ESSENCE_WAIT:
                return handleCraftingEssenceWait();
            case REPAIRING_POUCHES:
                return handleRepairingPouches();
            default:
                Logger.warn("Unknown state: " + currentState);
                currentState = ScriptState.CHECKING_INVENTORY;
                return 100;
        }
    }
    
    private int handleRuneSelection() {
        if (runeSelectionComplete) {
            // Rune selection complete
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        // Show rune category selection dialog
        if (!runeSelectionDialogShown) {
            showRuneSelectionDialog();
            runeSelectionDialogShown = true;
            return 100;
        }
        
        // Wait for user selection
        return 100;
    }
    
    private void showRuneSelectionDialog() {
        // Rune category selection
        
        for (RuneCategory category : RuneCategory.values()) {
            if (category.isAvailable(playerRunecraftingLevel)) {
                // Available category
            } else {
                // Unavailable category
            }
        }
        
        // Selection instructions
        
        // Create a proper DreamBot dialog for rune selection
        createRuneSelectionDialog();
    }
    
    private void createRuneSelectionDialog() {
        // Create a proper DreamBot dialog for rune selection
        // This will show a dialog with rune category options
        
        // For now, we'll use a simple approach with auto-selection
        // TODO: Implement proper dialog with user input
        
        RuneCategory selectedCategory = null;
        
        // Try Catalytic first (best XP rates)
        if (RuneCategory.CATALYTIC.isAvailable(playerRunecraftingLevel)) {
            selectedCategory = RuneCategory.CATALYTIC;
        }
        // Then Elemental (good for lower levels)
        else if (RuneCategory.ELEMENTAL.isAvailable(playerRunecraftingLevel)) {
            selectedCategory = RuneCategory.ELEMENTAL;
        }
        // Finally Combination (placeholder for future development)
        else if (RuneCategory.COMBINATION.isAvailable(playerRunecraftingLevel)) {
            selectedCategory = RuneCategory.COMBINATION;
        }
        
        if (selectedCategory != null) {
            selectedRuneCategory = selectedCategory.getName();
            // Auto-selected category
            
            runeSelectionComplete = true;
            currentState = ScriptState.CHECKING_INVENTORY;
        } else {
            // No categories available
        }
    }
    
    private int handleCheckingInventory() {
        // Checking inventory
        
        // Check if game is ending or has ended
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        if (gameStartWidget != null && gameStartWidget.isVisible()) {
            if (gameStartWidget.getTextColor() == 52448) {
                Logger.info("Game ending/ended detected, handling cleanup...");
                return handleGameEndCleanup();
            }
        }
        
        // PRIORITY: Check if we're stuck inside the giant portal mining area
        if (isInGiantPortalArea(Players.getLocal().getTile())) {
            // Check if game is still running
            boolean gameRunning = (gameStartWidget != null && gameStartWidget.isVisible() && 
                                 gameStartWidget.getTextColor() == 16439114);
            
            if (gameRunning) {
                Tile currentTile = Players.getLocal().getTile();
                Logger.info("🔍 CHECKING_INVENTORY: Detected in giant portal area at (" + currentTile.getX() + ", " + currentTile.getY() + ", " + currentTile.getZ() + ") and game is running, transitioning to giant mining...");
                currentState = ScriptState.MINING_HUGE_GUARDIAN_REMAINS;
                return 100;
            } else {
                Tile currentTile = Players.getLocal().getTile();
                Logger.info("🔍 CHECKING_INVENTORY: Detected in giant portal area at (" + currentTile.getX() + ", " + currentTile.getY() + ", " + currentTile.getZ() + ") but game not running, exiting...");
                currentState = ScriptState.EXITING_GIANT_REMAINS_PORTAL;
                return 100;
            }
        }
        
        // Check if game has started
        boolean gameStarted = isGameStarted();
        if (gameStarted) {
            hasMinedThisGame = false; // Reset mining flag for new game
            Logger.info("Game has started, proceeding with normal flow...");
            
            // Don't reset repair flag here - let it persist until actual repair
        // Only reset at script startup, not during game cycles
            
            // Reset performance tracking for new game cycle
            Logger.info("🔧 PERFORMANCE RESET: Game started, resetting performance tracking for new cycle");
            resetPouchPerformanceTracking();
        }
        
        // Handle normal game flow
        return handleNormalGameFlow();
    }
    
    /**
     * Handle cleanup when game is ending or has ended
     */
    private int handleGameEndCleanup() {
        Logger.info("Game ending/ended - performing cleanup...");
        
        // Priority 1: Exit special areas
        if (isInAltarArea()) {
            Logger.info("In altar area, exiting...");
            currentState = ScriptState.EXITING_PORTAL;
            return 100;
        }
        
        if (isInGiantPortalArea(Players.getLocal().getTile())) {
            Tile currentTile = Players.getLocal().getTile();
            Logger.info("🚨 DETECTED IN GIANT PORTAL AREA at (" + currentTile.getX() + ", " + currentTile.getY() + ", " + currentTile.getZ() + "), exiting...");
            currentState = ScriptState.CHECKING_INVENTORY; // Will handle exit in next loop
            return 100;
        }
        
        if (inMine) {
            Logger.info("In mine, exiting...");
            currentState = ScriptState.EXIT_MINING_AREA;
            return 100;
        }
        
        // Priority 2: Handle inventory items
        int guardianStoneCount = Inventory.count(item -> item != null && item.getName().toLowerCase().contains("guardian elemental stone"));
        int chargedCellCount = Inventory.count(CHARGED_CELL);
        int regularRuneCount = Inventory.count(item -> item != null && item.getName().toLowerCase().endsWith(" rune"));
        int unchargedCellCount = Inventory.count(UNCHARGED_CELL);
        
        if (guardianStoneCount > 0) {
            Logger.info("Found " + guardianStoneCount + " Guardian stones, powering up guardian...");
            currentState = ScriptState.POWERING_GUARDIAN;
            return 100;
        }
        
        if (chargedCellCount > 0) {
            Logger.info("Found " + chargedCellCount + " charged cells, clicking cell tile...");
            currentState = ScriptState.CLICKING_CELL_TILE;
                return 100;
        }
        
        if (regularRuneCount > 0) {
            Logger.info("Found " + regularRuneCount + " runes, depositing...");
            currentState = ScriptState.DEPOSITING_RUNES;
            return 100;
        }
        
        if (shouldGetUnchargedCells()) {
            currentState = ScriptState.GETTING_UNCHARGED_CELLS;
            return 100;
        }
        
        // Priority 3: Move to mine for next game
        Logger.info("Cleanup complete, moving to mine for next game...");
        currentState = ScriptState.ENTER_MINING_AREA;
                return 100;
    }
    
    /**
     * Handle normal game flow when game is running
     */
    private int handleNormalGameFlow() {
        // Priority 0: Check for giant mining portal first (this is the exception)
        WidgetChild minePortalWidget = Widgets.getWidgetChild(GIANT_REMAINS_PORTAL_WIDGET_ID, GIANT_REMAINS_PORTAL_WIDGET_CHILD);
        boolean giantPortalActive = (minePortalWidget != null && minePortalWidget.isVisible());
        
        // Priority 1: Power up guardian if we have rocks (guardian stones) - EXCEPT if giant portal is open
        if (!giantPortalActive) {
            int guardianStoneCount = getGuardianStoneCount();
            if (guardianStoneCount > 0) {
                Logger.info("Found " + guardianStoneCount + " Guardian stones (rocks), powering up guardian...");
                currentState = ScriptState.POWERING_GUARDIAN;
                return 100;
            }
        }
        
        // Priority 2: Exit special areas if needed
        if (isInAltarArea()) {
            Logger.info("In altar area, exiting...");
            currentState = ScriptState.EXITING_PORTAL;
            return 100;
        }
        
        if (isInGiantPortalArea(Players.getLocal().getTile())) {
            // Check if game is still running
            WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
            boolean gameRunning = (gameStartWidget != null && gameStartWidget.isVisible() && 
                                 gameStartWidget.getTextColor() == 16439114);
            
            if (gameRunning) {
                Tile currentTile = Players.getLocal().getTile();
                Logger.info("🚨 DETECTED IN GIANT PORTAL AREA at (" + currentTile.getX() + ", " + currentTile.getY() + ", " + currentTile.getZ() + ") and game is running, continuing giant mining...");
                currentState = ScriptState.MINING_HUGE_GUARDIAN_REMAINS;
                return 100;
            } else {
                Tile currentTile = Players.getLocal().getTile();
                Logger.info("🚨 DETECTED IN GIANT PORTAL AREA at (" + currentTile.getX() + ", " + currentTile.getY() + ", " + currentTile.getZ() + ") but game not running, exiting...");
                currentState = ScriptState.EXITING_GIANT_REMAINS_PORTAL;
                return 100;
            }
        }
        
        if (inMine) {
            Logger.info("In mine, continuing mining...");
            currentState = ScriptState.MINING_FRAGMENTS;
            return 100;
        }
        
        // Priority 3: Check if inventory is full (means we have essence to process)
        // Only check this when we're not in special areas (mines/altars)
        if (Inventory.isFull()) {
            Logger.info("Inventory is full - must have essence to process, entering guardian...");
            currentState = ScriptState.MOVING_TO_ALTAR_GUARDIAN;
            return 100;
        }
        
        // Priority 4: Handle inventory items
        int regularRuneCount = Inventory.count(item -> item != null && item.getName().toLowerCase().endsWith(" rune"));
        int unchargedCellCount = Inventory.count(UNCHARGED_CELL);
        
        if (regularRuneCount > 0) {
            Logger.info("Found " + regularRuneCount + " runes, depositing...");
            currentState = ScriptState.DEPOSITING_RUNES;
            return 100;
        }
        
        if (shouldGetUnchargedCells()) {
                currentState = ScriptState.GETTING_UNCHARGED_CELLS;
                return 100;
            }
        
        // Priority 5: Check for fragments before entering mine
        int fragmentCount = Inventory.count(GUARDIAN_FRAGMENT);
        
        if (fragmentCount > 0) {
            Logger.info("Found " + fragmentCount + " fragments, crafting essence...");
            currentState = ScriptState.CRAFTING_ESSENCE;
            return 100;
        }
        
        // Priority 6: Move to mine
        Logger.info("No fragments found, ready to mine, entering mine...");
            currentState = ScriptState.ENTER_MINING_AREA;
        return 100;
        }
        
    /**
     * Check if we're in an altar area (simplified check)
     */
    private boolean isInAltarArea() {
        // This is a simplified check - you may need to adjust based on your altar detection logic
        Tile currentTile = Players.getLocal().getTile();
        double distanceFromMainArea = currentTile.distance(new Tile(3618, 9502, 0));
        return distanceFromMainArea > 100; // If we're far from main area, we're probably in an altar
    }
    
    /**
     * Check if game has started
     */
    private boolean isGameStarted() {
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        if (gameStartWidget != null && gameStartWidget.isVisible()) {
            return gameStartWidget.getTextColor() == 16439114;
        }
        return false;
    }
    
    /**
     * Helper method to fill rune pouches with essence
     * Just fills the pouches - doesn't handle any state logic
     */
    private void fillRunePouches() {
        // Check cooldown to prevent excessive clicking
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastPouchFillTime < POUCH_FILL_COOLDOWN) {
            // Pouch fill cooldown active
            return;
        }
        
        // Filling rune pouches
        
        // Reset emptying counter when we start filling pouches
        pouchEmptyingAttempts = 0;
        
        // Check if we have essence to fill pouches with
        int essenceCount = Inventory.count(GUARDIAN_ESSENCE);
        if (essenceCount == 0) {
            Logger.info("No essence to fill pouches with");
            return;
        }
        
        // Try to fill each pouch that is empty
        boolean filledAnyPouch = false;
        java.util.List<Integer> pouchSlots = getCachedPouchSlots();
        
        for (int slot : pouchSlots) {
            if (isPouchEmpty(slot)) {
                String pouchType = getPouchType(slot);
                
                // Skip Divine rune pouches (magic pouches)
                if (pouchType.toLowerCase().contains("divine")) {
                    Logger.info("Divine rune pouch detected in slot " + slot + " - skipping");
                    continue;
                }
                
                // Filling pouch
                if (fillPouchDirectly(slot)) {
                filledAnyPouch = true;
                Sleep.sleep(100, 150);
                }
            }
        }
        
        if (filledAnyPouch) {
            // Filled at least one pouch
            // Set cooldown timestamp to prevent immediate re-filling
            lastPouchFillTime = currentTime;
            } else {
            Logger.info("All pouches are full or no essence available");
        }
    }
    
    /**
     * Helper method to empty rune pouches
     * @return ScriptState to transition to after emptying
     */
    private ScriptState emptyRunePouches() {
        Logger.info("Emptying rune pouches...");
        
        boolean hasFullPouches = !isPouchEmpty(0) || !isPouchEmpty(1) || !isPouchEmpty(2);
        
        if (!hasFullPouches) {
            Logger.info("No full pouches to empty");
            pouchEmptyingAttempts = 0;
            return ScriptState.CHECKING_INVENTORY;
        }
        
        pouchEmptyingAttempts++;
        if (pouchEmptyingAttempts > MAX_POUCH_EMPTYING_ATTEMPTS) {
            Logger.warn("Too many pouch emptying attempts, forcing exit");
            pouchEmptyingAttempts = 0;
            return ScriptState.EXITING_PORTAL;
        }
        
        boolean emptiedAnyPouch = false;
        java.util.List<Integer> pouchSlots = getCachedPouchSlots();
        
        for (int slot : pouchSlots) {
            if (!isPouchEmpty(slot)) {
                String pouchType = getPouchType(slot);
                
                if (pouchType.toLowerCase().contains("divine")) {
                    continue;
                }
                
                Logger.info("Emptying " + pouchType + " in slot " + slot + "...");
                if (emptyPouchDirectly(slot)) {
                emptiedAnyPouch = true;
                Sleep.sleep(100, 150);
                }
            }
        }
        
        if (emptiedAnyPouch) {
            Sleep.sleep(800);
        }
        
        if (!emptiedAnyPouch) {
            return ScriptState.EXITING_PORTAL;
        } else {
            pouchEmptyingAttempts = 0;
            return ScriptState.AT_ALTAR;
        }
    }
    
    private int handleClickingCellTile() {
        Logger.info("Clicking cell tile to charge cells...");
        
        // Look for cell tile
        GameObject cellTile = GameObjects.closest(obj -> 
            obj != null && 
            obj.getName().toLowerCase().contains("cell tile") &&
            obj.hasAction("Use")
        );
        
        if (cellTile != null) {
            if (cellTile.interact("Use")) {
                Logger.info("Successfully clicked cell tile");
                Sleep.sleep(1000, 1500); // Wait for charging animation
                currentState = ScriptState.CHECKING_INVENTORY;
                return 100;
            }
        } else {
            Logger.warn("Cell tile not found! Make sure you're in the correct area");
            return 200;
        }
        
        return 100;
    }
    
    private int handleGettingUnchargedCells() {
        Logger.info("Getting uncharged cells from table...");
        
        // Check if we have enough uncharged cells now
        int unchargedCellCount = Inventory.count(UNCHARGED_CELL);
        if (unchargedCellCount >= 10) {
            Logger.info("Have enough uncharged cells (" + unchargedCellCount + "/10), continuing with script");
            hasCheckedUnchargedCells = true;
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        Logger.info("Still need more uncharged cells (" + unchargedCellCount + "/10)");
        
        // Look for the uncharged cells table
        GameObject unchargedCellsTable = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == UNCHARGED_CELLS_TABLE_ID &&
            obj.hasAction("Take-10")
        );
        
        if (unchargedCellsTable != null) {
            // Check if we're close enough to the table
            double distance = Players.getLocal().getTile().distance(unchargedCellsTable.getTile());
            if (distance > 5) {
                Logger.info("Too far from uncharged cells table (" + distance + " tiles), walking to it...");
                Walking.walk(unchargedCellsTable.getTile());
                Sleep.sleep(300, 350);
                return 100;
            }
            
            // We're close enough, try to take cells
            if (unchargedCellsTable.interact("Take-10")) {
                Logger.info("Successfully took uncharged cells from table");
                Sleep.sleep(10, 20);
                return 100;
            }
        } else {
            Logger.warn("Uncharged cells table not found! Make sure you're in the correct area");
            return 200;
        }
        
        return 100;
    }
    
    private int handleMiningFragments() {
        // FIRST: Check if we're actually in the mining area
        if (!isInMiningArea()) {
            Logger.info("Not in mining area, entering mine first...");
            currentState = ScriptState.ENTER_MINING_AREA;
            return 100;
        }
        
        // SECOND: Check if game has started before mining
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        if (gameStartWidget != null && gameStartWidget.isVisible()) {
            // Check if game has started (text color 16439114 indicates game start)
            if (gameStartWidget.getTextColor() != 16439114) {
                Logger.info("Text color 16439114, Game hasn't started yet, waiting in mine for game to begin...");
                
                // Check if pouches need repair while waiting (with 1-minute cooldown)
                if (hasDegradedPouches()) {
                    Logger.info("🔧 POUCH REPAIR CHECK: Game not started - pouches need repair, transitioning to repair...");
                    currentState = ScriptState.REPAIRING_POUCHES;
                    return 100;
                }
                
                // Don't reset performance tracking here - let it persist for the next game cycle
                Logger.info("🔧 REPAIR CHECK: No repair needed, performance tracking will persist for next game");
                
                return 100; // Stay in mine and wait
            }
            
            // Check if game has ended (text color 52448 indicates game end)
            if (gameStartWidget.getTextColor() == 52448) {
                Logger.info("Text color 52448, Game ended while mining, waiting for next game...");
                
                // Check if pouches need repair while waiting
                // if (hasDegradedPouches()) {
                //     Logger.info("🔧 POUCH REPAIR CHECK: Game ended - pouches need repair, transitioning to repair...");
                //     currentState = ScriptState.REPAIRING_POUCHES;
                //     return 100;
                // }
                
                return 100;
            }
        } else {
            Logger.info("Game widget not visible, Game hasn't started yet, waiting in mine for game to begin...");
            
            // Check if pouches need repair while waiting
            // if (hasDegradedPouches()) {
            //     Logger.info("🔧 POUCH REPAIR CHECK: Widget not visible - pouches need repair, transitioning to repair...");
            //     currentState = ScriptState.REPAIRING_POUCHES;
            //     return 100;
            // }
            
            return 100; // Stay in mine and wait
        }
        
        // Ensure inventory tab is open before we begin mining when game is running
        // Inventory tab widget: 161, 62
        WidgetChild inventoryTab = Widgets.getWidgetChild(161, 62);
        if (inventoryTab != null && inventoryTab.isVisible()) {
            inventoryTab.interact();
            Sleep.sleep(100, 150);
        }
        
        // Check if we already have enough fragments
        int currentFragments = Inventory.count(GUARDIAN_FRAGMENT);
        
        int targetFragments = getTargetFragments();
        if (currentFragments >= targetFragments) {
            Logger.info("Have enough fragments (" + currentFragments + "/" + targetFragments + "), exiting mine");
            currentState = ScriptState.EXIT_MINING_AREA;
            return 100;
        }
        
        // Start mining once, then switch to passive mode
        GameObject largeRemains = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == LARGE_GUARDIAN_REMAINS_ID &&
            obj.hasAction("Mine")
        );
        
        if (largeRemains != null) {
            Logger.info("Found large guardian remains, starting to mine...");
            if (largeRemains.interact("Mine")) {
                Logger.info("Started mining large guardian remains, switching to passive mode");
                currentState = ScriptState.PASSIVE_MINING;
                return 200;
            }
        } else {
            // Fallback to regular guardian remains
            GameObject guardianRemains = GameObjects.closest(obj -> 
                obj != null && 
                obj.getID() == GUARDIAN_REMAINS_ID &&
                obj.hasAction("Mine")
            );
            
            if (guardianRemains != null) {
                Logger.info("Found regular guardian remains, starting to mine...");
                if (guardianRemains.interact("Mine")) {
                    Logger.info("Started mining guardian remains, switching to passive mode");
                    currentState = ScriptState.PASSIVE_MINING;
                    return 200;
                }
            } else {
                Logger.warn("No guardian remains found! Make sure you're in the mining area");
                return 200;
            }
        }
        
        return 100;
    }
    
    
    private int handleCraftingEssence() {
        // Reset progress tracking when starting crafting
        essenceCraftingWaitTime = 0;
        lastFragmentCount = Inventory.count(GUARDIAN_FRAGMENT);
        lastProgressCheck = System.currentTimeMillis();
        
        // Check if game has ended while crafting
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        if (gameStartWidget != null && gameStartWidget.isVisible()) {
            if (gameStartWidget.getTextColor() == 52448) {
                Logger.info("Game ended while crafting, going to game end...");
                currentState = ScriptState.GAME_ENDED;
                return 100;
            }
        }
        
        // Check for giant remains portal if we have less than 15 essence
        int essenceCount = Inventory.count(GUARDIAN_ESSENCE);
        if (essenceCount < 15) {
            // CRITICAL: Also check inventory slots - only go if we have room (< 15 items)
            int emptySlots = Inventory.count(item -> item == null);
            int filledSlots = 28 - emptySlots;
            
            if (filledSlots < 15) {
            WidgetChild minePortalWidget = Widgets.getWidgetChild(GIANT_REMAINS_PORTAL_WIDGET_ID, GIANT_REMAINS_PORTAL_WIDGET_CHILD);
            
            if (minePortalWidget != null && minePortalWidget.isVisible()) {
                currentState = ScriptState.MOVING_TO_GIANT_REMAINS_PORTAL;
                return 100;
            }
            }
        }
        
        // Check if we have fragments to craft with
        int fragmentCount = Inventory.count(GUARDIAN_FRAGMENT);
        
        if (fragmentCount == 0) {
            Logger.info("No fragments to craft with, going back to mine for more fragments");
            hasMinedThisGame = false; // Reset mining flag to allow re-mining
            currentState = ScriptState.ENTER_MINING_AREA;
            return 100;
        }
        
        // Look for the workbench to craft essence from fragments
        GameObject workbench = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == WORKBENCH_ID &&
            obj.hasAction("Work-at")
        );
        
        if (workbench != null) {
            // Use click while walking for workbench - try to click when within 8 tiles
            if (clickWhileWalking(workbench, "Work-at", 8)) {
                Sleep.sleep(10, 20);
                currentState = ScriptState.CRAFTING_ESSENCE_WAIT;
                return 50; // Faster transition to waiting state
            }
            // If clickWhileWalking returns false, we're still walking towards it
            return 50; // Faster checking while walking
        } else {
            Logger.warn("Workbench not found! Make sure you're in the Guardians of the Rift area");
            return 100; // Faster retry when workbench not found
        }
    }
    
    private int handleImbuingRunes() {
        // Check if game has ended or is waiting to start
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        if (gameStartWidget != null && gameStartWidget.isVisible()) {
            // Check if game has ended (text color 52448 indicates game end)
            if (gameStartWidget.getTextColor() == 52448) {
                currentState = ScriptState.CHECKING_INVENTORY;
                return 100;
            }
            
            // Check if game hasn't started yet (text color not 16439114)
            if (gameStartWidget.getTextColor() != 16439114) {
                currentState = ScriptState.WAITING_FOR_GAME_START;
                return 100;
            }
        }
        
        // Check if we're already at the altar (use cached altar if available)
        GameObject altar = cachedAltar;
        
        // If we don't have a cached altar, try to find one
        if (altar == null || !altarCacheValid) {
            altar = GameObjects.closest(obj -> 
            obj != null && 
            obj.hasAction("Craft-rune")
        );
            
            if (altar != null) {
                // Cache it for next time
                cachedAltar = altar;
                altarCacheValid = true;
            }
        } else {
            // Using cached altar
        }
        
        if (altar != null) {
            // Cache the exit portal while we're at the altar (within 3 tiles)
            cacheAltarExitPortal();
            currentState = ScriptState.AT_ALTAR;
            return 100;
        }
        
        // Check if we have guardian stones that need to be used first
        int guardianStoneCount = getGuardianStoneCount();
        if (guardianStoneCount > 0) {
            currentState = ScriptState.POWERING_GUARDIAN;
            return 100;
        }
        
        // Find the best active Guardian to use
        int guardianId = findActiveGuardian();
        if (guardianId == -1) {
            Logger.warn("No active Guardian found! Waiting for Guardian to become active...");
            return 200;
        }
        
        // Get Guardian coordinates and check if we need to move there
        Tile guardianTile = getGuardianCoordinates(guardianId);
        if (guardianTile == null) {
            Logger.warn("Could not get coordinates for Guardian ID: " + guardianId);
            return 200;
        }
        
        // Check if we're close enough to the guardian portal (within 5 tiles)
        Tile currentTile = Players.getLocal().getTile();
        double distance = currentTile.distance(guardianTile);
        
        if (distance > 5) {
            if (Walking.walk(guardianTile)) {
                Sleep.sleep(300, 400);
                return 100;
            } else {
                Logger.warn("Failed to walk to guardian portal");
                return 100;
            }
        }
        
        // Try to find Guardian and use click while walking
        GameObject guardian = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == guardianId &&
            obj.hasAction("Enter")
        );
        
        if (guardian != null) {
            // Use click while walking - try to click when within 25 tiles (some portals like Cosmic are far)
            if (clickWhileWalking(guardian, "Enter", 25)) {
                Sleep.sleep(1500, 2000); // Wait longer for portal transition
                // Stay in MOVING_TO_ALTAR_GUARDIAN state and let next loop check if we're at altar
                return 200;
            }
            // If clickWhileWalking returns false, we're still walking towards it
            return 100;
        } else {
            Logger.warn("Active Guardian not found at expected location! Make sure you're in the correct area");
            return 200;
        }
    }
    
    
    private int handleContributingToRift() {
        Logger.info("Contributing to Great Guardian...");
        
        // Look for the Great Guardian to contribute imbued runes
        NPC greatGuardian = NPCs.closest(npc -> 
            npc != null && 
            npc.getIndex() == GREAT_GUARDIAN_NPC_ID &&
            npc.hasAction("Contribute")
        );
        
        if (greatGuardian != null) {
            if (greatGuardian.interact("Contribute")) {
                Logger.info("Started contributing to Great Guardian");
                Sleep.sleep(10, 20);
                currentState = ScriptState.CHECKING_INVENTORY;
                return 200;
            }
        } else {
            Logger.warn("Great Guardian not found! Make sure you're in the Guardians of the Rift area");
            return 200;
        }
        
        return 100;
    }
    
    
    
    
    
    
    
    private int handleExitingAltarPortal() {
        Logger.info("Exiting altar area through portal...");
        
        // Use cached portal that we found when entering the altar
        if (cachedExitPortal != null && portalCacheValid && cachedExitPortalLocation != null) {
            Logger.info("Using cached exit portal: " + cachedExitPortal.getName() + " (ID: " + cachedExitPortal.getID() + ")");
            
            // Check distance to portal location
            Tile currentTile = Players.getLocal().getTile();
            double distanceToPortal = currentTile.distance(cachedExitPortalLocation);
            Logger.info("Distance to portal: " + distanceToPortal + " tiles");
            
            // If we're more than 15 tiles away, walk closer first
            if (distanceToPortal > 15) {
                Logger.info("Portal is too far away (" + distanceToPortal + " tiles), walking closer...");
                Walking.walk(cachedExitPortalLocation);
                return 500; // Give time to walk
            }
            
            // Try to interact with portal
            if (cachedExitPortal.interact("Use")) {
                Logger.info("Successfully exited altar area through portal");
                Sleep.sleep(1500, 2000); // Wait longer for portal transition
                
                // Clear the altar and portal cache since we're leaving the altar area
                clearAltarObjectCache();
                clearAltarPortalCache();
                
                // Wait for portal transition to complete, then check location
                Logger.info("Portal interaction successful, waiting for transition to complete...");
                currentState = ScriptState.WAITING_FOR_PORTAL_TRANSITION;
                return 200;
        } else {
                Logger.warn("Failed to interact with cached exit portal");
        return 100;
    }
            } else {
            Logger.warn("No cached exit portal found! This shouldn't happen if we properly cached it at altar entry");
                return 200;
        }
    }
    
    private int handleWaitingForAltarPortalTransition() {
        // Check if we're back in the main minigame area
                Tile currentTile = Players.getLocal().getTile();
                double distanceFromMainArea = currentTile.distance(new Tile(3618, 9502, 0));
        
                if (distanceFromMainArea <= 100) {
                    Logger.info("Successfully returned to main area, checking for giant portal before powering up guardian");
                    
                    // PRIORITY: Check for giant portal first before powering up guardian (using same logic as crafting)
                    Logger.info("🔍 GIANT PORTAL DEBUG: Checking widget " + GIANT_REMAINS_PORTAL_WIDGET_ID + ", " + GIANT_REMAINS_PORTAL_WIDGET_CHILD);
                    WidgetChild minePortalWidget = Widgets.getWidgetChild(GIANT_REMAINS_PORTAL_WIDGET_ID, GIANT_REMAINS_PORTAL_WIDGET_CHILD);
                    
                    Logger.info("🔍 GIANT PORTAL DEBUG: Widget exists: " + (minePortalWidget != null));
                    if (minePortalWidget != null) {
                        Logger.info("🔍 GIANT PORTAL DEBUG: Widget visible: " + minePortalWidget.isVisible());
                        Logger.info("🔍 GIANT PORTAL DEBUG: Widget text: '" + minePortalWidget.getText() + "'");
                        Logger.info("🔍 GIANT PORTAL DEBUG: Widget actions: " + java.util.Arrays.toString(minePortalWidget.getActions()));
                    } else {
                        Logger.info("🔍 GIANT PORTAL DEBUG: Widget is null - portal may not be available");
                    }
                    
                    if (minePortalWidget != null && minePortalWidget.isVisible()) {
                        Logger.info("✅ Giant remains portal detected after exiting altar, prioritizing portal over guardian power-up");
                        currentState = ScriptState.CHECKING_GIANT_REMAINS_PORTAL;
                        return 100;
                    }
                    
                    Logger.info("❌ No giant portal detected, proceeding to power up guardian");
                    currentState = ScriptState.POWERING_GUARDIAN;
            return 100;
                } else {
            return 200; // Wait a bit longer
        }
    }
    
    private int handlePoweringGuardian() {
        Tile currentTile = Players.getLocal().getTile();
        
        // Check if we're in the main area (should not be in altar area when powering guardian)
        double distanceFromMainArea = currentTile.distance(new Tile(3618, 9502, 0));
        if (distanceFromMainArea > 100) {
            Logger.warn("❌ IN ALTAR AREA! Cannot power guardian from here! Distance from main area: " + distanceFromMainArea);
            Logger.warn("❌ Need to exit altar first - going back to exiting portal");
            currentState = ScriptState.EXITING_PORTAL;
            return 100;
        }
        
        // Check if we still have Guardian elemental stones to use
        int actualStoneCount = getGuardianStoneCount();
        
        if (actualStoneCount == 0) {
            // No more Guardian elemental stones to use
            currentState = ScriptState.PLACING_CELL;
            return 100;
        }
        
        // Giant portal check removed - now handled at altar exit for better prioritization
        
        // Still have Guardian elemental stones to use
        
        // Look for The Great Guardian NPC
        NPC greatGuardian = NPCs.closest(npc -> 
            npc != null && 
            npc.getIndex() == GREAT_GUARDIAN_NPC_ID &&
            npc.hasAction("Power-up")
        );
        
        if (greatGuardian != null) {
            if (greatGuardian.interact("Power-up")) {
                Sleep.sleep(10, 20);
                return 100; // Stay in this state to check for more stones
            }
        } else {
            Logger.warn("The Great Guardian not found! Make sure you're in the correct area");
            return 200;
        }
        
        return 100;
    }
    
    private int handlePlacingCell() {
        // Check if we still have charged cells to place (exclude uncharged cells)
        int cellCount = Inventory.count(item -> item != null && 
            item.getName().toLowerCase().contains("cell") && 
            !item.getName().toLowerCase().contains("uncharged"));
        if (cellCount == 0) {
            // No more charged cells to place
            currentState = ScriptState.DEPOSITING_RUNES;
            return 100;
        }
        
        // Still have charged cells to place
        
        // First try to find cell tile at exact location (3608, 9503, 0)
        GameObject cellTile = GameObjects.closest(obj -> 
            obj != null && 
            obj.getTile().getX() == 3608 && 
            obj.getTile().getY() == 9503 &&
            obj.getTile().getZ() == 0 &&
            obj.hasAction("Place-cell")
        );
        
        if (cellTile != null) {
            if (cellTile.interact("Place-cell")) {
                Sleep.sleep(10, 20);
                return 100; // Stay in this state to check for more cells
            }
        }
        
        // If not found at exact location, search for any cell tile with "Place-cell" action
        Logger.info("Cell tile not found at exact location, searching for any cell tile...");
        cellTile = GameObjects.closest(obj -> 
            obj != null && 
            obj.hasAction("Place-cell")
        );
        
        if (cellTile != null) {
            Logger.info("Found cell tile at " + cellTile.getTile().getX() + ", " + cellTile.getTile().getY() + " (ID: " + cellTile.getID() + ")");
            if (cellTile.interact("Place-cell")) {
                Logger.info("Successfully placed cell tile, checking for more...");
                Sleep.sleep(10, 20);
                return 100; // Stay in this state to check for more cells
            }
        } else {
            Logger.warn("No cell tile found anywhere! Make sure you're near the Great Guardian");
            return 200;
        }
        
        return 100;
    }
    
    private int handleDepositingRunes() {
        // Giant portal check removed - now handled at altar exit for better prioritization
        
        // First, drop any portal talismans in inventory (they're not worth depositing)
        List<org.dreambot.api.wrappers.items.Item> portalTalismans = Inventory.all(item -> 
            item != null && item.getName().toLowerCase().contains("portal talisman")
        );
        
        if (!portalTalismans.isEmpty()) {
            Logger.info("Found " + portalTalismans.size() + " portal talisman(s), dropping them...");
            for (org.dreambot.api.wrappers.items.Item talisman : portalTalismans) {
                if (talisman.interact("Drop")) {
                    Logger.info("Dropped: " + talisman.getName());
                    Sleep.sleep(100, 200);
                }
            }
        }
        
        // Check if we still have runes to deposit (both imbued and regular runes)
        int imbuedRuneCount = Inventory.count(IMBUED_RUNE);
        int regularRuneCount = Inventory.count(item -> item != null && item.getName().toLowerCase().endsWith(" rune"));
        int totalRuneCount = imbuedRuneCount + regularRuneCount;
        
        if (totalRuneCount == 0) {
            // No more runes to deposit
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        // Still have runes to deposit
        
        // Check if we're close to the deposit pool location (within 10 tiles)
        Tile currentTile = Players.getLocal().getTile();
        Tile depositPoolLocation = new Tile(3609, 9487, 0);
        double distanceToDepositPool = currentTile.distance(depositPoolLocation);
        
        if (distanceToDepositPool > 10) {
            Walking.walk(depositPoolLocation);
            return 100;
        }
        
        // Look for the deposit pool (should be visible now that we're close)
        GameObject depositPool = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == DEPOSIT_POOL_ID &&
            obj.hasAction("Deposit-runes")
        );
        
        if (depositPool != null) {
            if (depositPool.interact("Deposit-runes")) {
                Logger.info("Successfully deposited runes, checking for more...");
                Sleep.sleep(10, 20);
                return 100; // Stay in this state to check for more runes
            } else {
                Logger.warn("Failed to interact with deposit pool, trying again...");
                return 100;
            }
        } else {
            Logger.warn("Deposit pool not found! Make sure you're in the correct area");
            return 200;
        }
    }
    
    private int handleCheckingGiantRemainsPortal() {
        Logger.info("Checking if giant remains portal is available...");
        
        // Check if mine portal widget is visible
        WidgetChild minePortalWidget = Widgets.getWidgetChild(GIANT_REMAINS_PORTAL_WIDGET_ID, GIANT_REMAINS_PORTAL_WIDGET_CHILD);
        Logger.info("🔍 GIANT REMAINS PORTAL CHECK: Widget exists: " + (minePortalWidget != null) + 
                   ", Visible: " + (minePortalWidget != null && minePortalWidget.isVisible()));
        
        if (minePortalWidget != null && minePortalWidget.isVisible()) {
            // Check if it has the correct texture ID for mine portal
            int textureId = minePortalWidget.getTextureId();
            Logger.info("🔍 GIANT REMAINS PORTAL TEXTURE: Current: " + textureId + ", Expected: " + GIANT_REMAINS_PORTAL_TEXTURE_ID);
            
            if (textureId == GIANT_REMAINS_PORTAL_TEXTURE_ID) {
                // Check if inventory is not full (< 15 items)
                int emptySlots = Inventory.count(item -> item == null);
                int filledSlots = 28 - emptySlots;
                if (filledSlots < 15) {
                    Logger.info("Giant remains portal is available! Inventory count: " + filledSlots + " (< 15), moving to portal location for huge guardian remains");
                currentState = ScriptState.MOVING_TO_GIANT_REMAINS_PORTAL;
                return 100;
                } else {
                    Logger.info("Giant remains portal is available but inventory is full (" + filledSlots + " >= 15), skipping portal");
                }
            } else {
                Logger.info("🔍 GIANT REMAINS PORTAL: Wrong texture ID, portal not ready");
            }
        } else {
            Logger.info("🔍 GIANT REMAINS PORTAL: Widget not visible or null");
        }
        
        // Portal not available, proceed with normal workbench crafting
        Logger.info("Giant remains portal not available, proceeding with workbench crafting");
        currentState = ScriptState.CRAFTING_ESSENCE;
        return 100;
    }
    
    private int handleMovingToGiantRemainsPortal() {
        Logger.info("Moving to giant remains portal location...");
        
        // Add movement attempt counter to prevent infinite loops
        if (!movingToGiantPortalAttempts.containsKey("attempts")) {
            movingToGiantPortalAttempts.put("attempts", 0);
        }
        
        int attempts = movingToGiantPortalAttempts.get("attempts");
        if (attempts > 10) {
            Logger.warn("⚠️ Too many movement attempts, giving up and returning to inventory check");
            movingToGiantPortalAttempts.put("attempts", 0); // Reset counter
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        movingToGiantPortalAttempts.put("attempts", attempts + 1);
        
        // Check if we're already in the giant remains portal area (inside the portal)
        Tile currentTile = Players.getLocal().getTile();
        if (isInGiantPortalArea(currentTile)) {
            Logger.info("Already inside giant remains portal area, starting to mine...");
            movingToGiantPortalAttempts.put("attempts", 0); // Reset counter on success
            currentState = ScriptState.MINING_HUGE_GUARDIAN_REMAINS;
            return 100;
        }
        
        // Check if the giant portal widget is still visible (portal hasn't disappeared)
        WidgetChild minePortalWidget = Widgets.getWidgetChild(GIANT_REMAINS_PORTAL_WIDGET_ID, GIANT_REMAINS_PORTAL_WIDGET_CHILD);
        if (minePortalWidget == null || !minePortalWidget.isVisible()) {
            Logger.info("Giant remains portal widget is no longer visible - portal has disappeared, returning to inventory check");
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        // Get the portal location from the widget
        Tile portalLocation = getGiantPortalLocation();
        Logger.info("🔍 PORTAL LOCATION: Parsed from widget: " + (portalLocation != null ? 
                   portalLocation.getX() + ", " + portalLocation.getY() : "null"));
        
        // Check if we're at the correct location to see the portal
        double distance = currentTile.distance(portalLocation);
        
        Logger.info("🔍 MOVEMENT: Portal location: " + portalLocation.getX() + ", " + portalLocation.getY() + 
                   " | Current: " + currentTile.getX() + ", " + currentTile.getY() + 
                   " | Distance: " + String.format("%.1f", distance));
        
        // More aggressive movement - reduce threshold and add movement validation
        if (distance > 10) {
            Logger.info("Too far from portal location (" + String.format("%.1f", distance) + " tiles), walking to portal location...");
            
            // Record starting position to check if we're actually moving
            Tile startTile = Players.getLocal().getTile();
            Walking.walk(portalLocation);
            Sleep.sleep(2000, 3000); // Wait longer for movement
            
            // Check if we actually moved
            Tile newTile = Players.getLocal().getTile();
            double movementDistance = startTile.distance(newTile);
            Logger.info("🔍 MOVEMENT CHECK: Started at " + startTile.getX() + ", " + startTile.getY() + 
                       " | Now at " + newTile.getX() + ", " + newTile.getY() + 
                       " | Moved " + String.format("%.1f", movementDistance) + " tiles");
            
            if (movementDistance < 1.0) {
                Logger.warn("⚠️ Movement failed - player didn't move much, trying again...");
                return 200; // Try again with longer wait
            }
            
            return 100;
        }
        
        Logger.info("Close enough to portal location, transitioning to entering portal...");
        currentState = ScriptState.ENTERING_GIANT_REMAINS_PORTAL;
        return 100;
    }
    
    private int handleEnteringGiantRemainsPortal() {
        Logger.info("Entering giant remains portal for huge guardian remains...");
        
        // FIRST: Check if we're already inside the giant portal area
        Tile currentTile = Players.getLocal().getTile();
        Logger.info("🔍 PRE-CHECK: Player at " + currentTile.getX() + ", " + currentTile.getY() + 
                   " | Giant portal area: X[3589-3610] Y[9490-9520] | In area: " + isInGiantPortalArea(currentTile));
        
        if (isInGiantPortalArea(currentTile)) {
            Logger.info("Already inside giant portal area, starting to mine...");
            currentState = ScriptState.MINING_HUGE_GUARDIAN_REMAINS;
            return 100;
        }
        
        // Check if the giant portal widget is still visible (portal hasn't disappeared)
        WidgetChild minePortalWidget = Widgets.getWidgetChild(GIANT_REMAINS_PORTAL_WIDGET_ID, GIANT_REMAINS_PORTAL_WIDGET_CHILD);
        if (minePortalWidget == null || !minePortalWidget.isVisible()) {
            Logger.info("Giant remains portal widget is no longer visible - portal has disappeared, returning to inventory check");
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        // Look for the giant remains portal at our current location (we should be at the correct coordinates)
        GameObject minePortal = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == GIANT_REMAINS_PORTAL_ENTRY_ID &&
            obj.hasAction("Enter")
        );
        
        Logger.info("🔍 PORTAL SEARCH: Looking for portal with ID " + GIANT_REMAINS_PORTAL_ENTRY_ID + 
                   " at current location: " + Players.getLocal().getTile().getX() + ", " + Players.getLocal().getTile().getY());
        
        if (minePortal != null) {
            Logger.info("✅ Found giant remains portal at " + minePortal.getTile().getX() + ", " + minePortal.getTile().getY());
            Logger.info("🔍 PORTAL DISTANCE: " + Players.getLocal().getTile().distance(minePortal.getTile()) + " tiles from portal");
            if (minePortal.interact("Enter")) {
                Logger.info("Successfully clicked giant remains portal, waiting for transition...");
                Sleep.sleep(2500, 3500); // Wait longer for portal transition
                
                // Poll player location multiple times to catch location updates
                // Sometimes the location doesn't update immediately after portal entry
                for (int attempt = 0; attempt < 5; attempt++) {
                currentTile = Players.getLocal().getTile();
                    Logger.info("🔍 LOCATION POLL " + (attempt + 1) + "/5: Player at " + currentTile.getX() + ", " + currentTile.getY());
                    
                    if (isInGiantPortalArea(currentTile)) {
                        Logger.info("✅ Successfully entered giant portal area on attempt " + (attempt + 1) + ", starting to mine...");
                        currentState = ScriptState.MINING_HUGE_GUARDIAN_REMAINS;
                        return 200;
                    }
                    
                    // If not in area yet, wait and try again
                    if (attempt < 4) {
                        Sleep.sleep(800, 1200);
                    }
                }
                
                // After all attempts, check one more time with debug info
                currentTile = Players.getLocal().getTile();
                Logger.info("🔍 FINAL CHECK: Player at " + currentTile.getX() + ", " + currentTile.getY() + 
                           " | Giant portal area: X[3589-3610] Y[9490-9520] | In area: " + isInGiantPortalArea(currentTile));
                
                if (isInGiantPortalArea(currentTile)) {
                    Logger.info("✅ Successfully entered giant portal area");
                    currentState = ScriptState.MINING_HUGE_GUARDIAN_REMAINS;
                    return 200;
                } else {
                    Logger.warn("❌ Portal interaction failed - not in portal area after multiple attempts");
                    Logger.info("Current location: " + currentTile.getX() + ", " + currentTile.getY() + " (not in portal area)");
                    Logger.info("🔍 DEBUG: Expected to be in area X[3589-3610] Y[9490-9520] but at " + currentTile.getX() + ", " + currentTile.getY());
                    
                    // Check if we're at least closer to the portal area
                    if (currentTile.getX() >= 3580 && currentTile.getX() <= 3600 && 
                        currentTile.getY() >= 9490 && currentTile.getY() <= 9520) {
                        Logger.info("🔍 CLOSE ENOUGH: Player is near giant portal area, might still be in transition...");
                        return 200; // Wait a bit more
                    } else {
                        Logger.warn("🔍 TOO FAR: Player is too far from expected portal area, returning to inventory check");
                        currentState = ScriptState.CHECKING_INVENTORY;
                        return 100;
                    }
                }
        } else {
                Logger.warn("Failed to interact with mine portal");
                currentState = ScriptState.MOVING_TO_GIANT_REMAINS_PORTAL;
                return 100;
        }
        } else {
            Logger.warn("❌ Giant remains portal not found! We may not be at the correct location. Going back to moving to portal...");
            currentState = ScriptState.MOVING_TO_GIANT_REMAINS_PORTAL;
        return 100;
        }
    }
    
    private int handleMiningHugeGuardianRemains() {
        // Check if we're actually in the giant remains portal area
        Tile currentTile = Players.getLocal().getTile();
        if (!isInGiantPortalArea(currentTile)) {
            Logger.info("Not in giant remains portal area, returning to normal flow");
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        // Check if inventory is full first
        if (Inventory.isFull()) {
            // Checking pouch status
            
            // Get cached pouches and check their status
            java.util.List<Integer> cachedPouches = getCachedPouchSlots();
            boolean hasAnyEmptyPouch = false;
            boolean allPouchesFull = true;
            
            // Loop through all cached pouches to determine their state
            for (int pouchSlot : cachedPouches) {
                if (isPouchEmpty(pouchSlot)) {
                    hasAnyEmptyPouch = true;
                    allPouchesFull = false;
                }
            }
            
            int essenceCount = Inventory.count(GUARDIAN_ESSENCE);
            
            if (hasAnyEmptyPouch && essenceCount > 0) {
                // We have empty pouches and essence - fill them to make room for more essence
                int emptyCount = 0;
                for (int slot : cachedPouches) {
                    if (isPouchEmpty(slot)) emptyCount++;
                }
                // Filling pouches
                fillRunePouches();
                return 100;
            } else if (allPouchesFull && cachedPouches.size() > 0) {
                // ALL pouches are full and inventory is full - we're done mining, exit portal
                // All pouches full, exiting giant portal
                currentState = ScriptState.EXITING_GIANT_REMAINS_PORTAL;
                return 100;
            } else {
                // Edge case: No empty pouches but also no essence, or no pouches at all
                Logger.info("No empty pouches or no essence, continuing to mine...");
                return 100;
            }
        }
        
        // Check if we're already mining (passive mining)
        if (Players.getLocal().isAnimating()) {
            return 1000; // Just wait while mining
        }
        
        // Look for huge guardian remains (ID 43720 in portal mine)
        GameObject hugeRemains = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == HUGE_GUARDIAN_REMAINS_ID &&
            obj.hasAction("Mine")
        );
        
        if (hugeRemains != null) {
            if (hugeRemains.interact("Mine")) {
                // Mining huge guardian remains
                Sleep.sleep(100, 150);
                return 100;
            }
        } else {
            Logger.warn("Huge guardian remains not found! Make sure you're in the portal mine");
            return 200;
        }
        
        return 100;
    }
    
    /**
     * Handle passive mining in giant remains portal area
     */
    private int handleGiantRemainsPassiveMining() {
        // Check if inventory is full (28 items)
        if (Inventory.isFull()) {
            // Checking pouch status
            
            // Get cached pouches and check their status
            java.util.List<Integer> cachedPouches = getCachedPouchSlots();
            boolean hasAnyEmptyPouch = false;
            boolean allPouchesFull = true;
            
            // Loop through all cached pouches to determine their state
            for (int pouchSlot : cachedPouches) {
                if (isPouchEmpty(pouchSlot)) {
                    hasAnyEmptyPouch = true;
                    allPouchesFull = false;
                }
            }
            
            int essenceCount = Inventory.count(GUARDIAN_ESSENCE);
            
            if (hasAnyEmptyPouch && essenceCount > 0) {
                // We have empty pouches and essence - fill them to make room for more essence
                int emptyCount = 0;
                for (int slot : cachedPouches) {
                    if (isPouchEmpty(slot)) emptyCount++;
                }
                // Filling pouches
                fillRunePouches();
                return 100;
            } else if (allPouchesFull && cachedPouches.size() > 0) {
                // ALL pouches are full and inventory is full - we're done mining, exit portal
                // All pouches full, exiting giant portal
                currentState = ScriptState.EXITING_GIANT_REMAINS_PORTAL;
                return 100;
            } else {
                // Edge case: No empty pouches but also no essence, or no pouches at all
                Logger.info("No empty pouches or no essence, exiting giant portal");
                currentState = ScriptState.EXITING_GIANT_REMAINS_PORTAL;
                return 100;
            }
        }
        
        // Just wait and watch the inventory fill up
        return 1000; // Check every 1 second
    }
    
    private int handleExitingGiantRemainsPortal() {
        // Exiting giant remains portal
        
        // Check if we're still in the giant portal area
                Tile currentTile = Players.getLocal().getTile();
                if (!isInGiantPortalArea(currentTile)) {
            // Successfully exited giant portal area
                    currentState = ScriptState.POWERING_GUARDIAN;
                return 200;
            }
        
        // Still in portal area - click the exit portal (guaranteed to be there)
        if (GameObjects.closest("Portal").interact("Enter")) {
            Sleep.sleep(1500, 2000); // Wait for portal transition
            return 200; // Check area again next loop
        } else {
            // Failed to interact with exit portal
            return 200;
        }
    }
    
    private int handleWaitingForGameStart() {
        Logger.info("Waiting for Guardians of the Rift game to start...");
        
        // FIRST: Check game state to understand what's happening
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        if (gameStartWidget != null && gameStartWidget.isVisible()) {
            // Game widget is visible - check what state the game is in
            if (gameStartWidget.getTextColor() == 16439114) {
                Logger.info("Game is already running! Switching to normal flow...");
                currentState = ScriptState.CHECKING_INVENTORY;
                return 100;
            } else if (gameStartWidget.getTextColor() == 52448) {
                Logger.info("Game has ended! Switching to game ended state...");
                currentState = ScriptState.GAME_ENDED;
                return 100;
            }
        }
        
        // Game widget not visible or game not started yet - proceed with startup logic
        
        // Check if we're in the mine
        if (isInMiningArea()) {
            Logger.info("Already in mine, waiting for game to start...");
            return 200; // Wait 2 seconds before checking again
        }
        
        // Not in mine - check if we have fragments to process first
        int fragmentCount = Inventory.count(GUARDIAN_FRAGMENT);
        
        if (fragmentCount > 0) {
            Logger.info("Found " + fragmentCount + " fragments at startup, processing them...");
                currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        // No fragments and no degraded pouches - check if we should get uncharged cells
        if (shouldGetUnchargedCells()) {
            currentState = ScriptState.GETTING_UNCHARGED_CELLS;
            return 100;
        }
        
        // Have enough cells, enter the mine via rubble
        Logger.info("Have enough uncharged cells, entering mine...");
        currentState = ScriptState.ENTER_MINING_AREA;
        return 100;
    }
    
    private int handleGameEndWarning() {
        Logger.info("Game ending soon! Depositing materials quickly...");
        
        // Check what materials we have and deposit them quickly
        int fragmentCount = Inventory.count(GUARDIAN_FRAGMENT);
        int essenceCount = Inventory.count(GUARDIAN_ESSENCE);
        int imbuedRuneCount = Inventory.count(IMBUED_RUNE);
        
        // Priority: Deposit imbued runes first (most valuable)
        if (imbuedRuneCount > 0) {
            Logger.info("Depositing " + imbuedRuneCount + " imbued runes quickly");
            currentState = ScriptState.DEPOSITING_RUNES;
            return 500; // Faster response
        }
        
        // If no imbued runes, try to power up guardian with essence
        if (essenceCount > 0) {
            Logger.info("Powering up guardian with " + essenceCount + " essence quickly");
            currentState = ScriptState.POWERING_GUARDIAN;
            return 500; // Faster response
        }
        
        // If only fragments, skip crafting and go straight to game end
        // Don't try to craft essence when game is ending - it causes loops
        if (fragmentCount > 0) {
            Logger.info("Game ending with " + fragmentCount + " fragments - skipping crafting, going to game end");
            currentState = ScriptState.GAME_ENDED;
            return 100;
        }
        
        // No materials to deposit, wait for game to end
        Logger.info("No materials to deposit, waiting for game to end");
        currentState = ScriptState.GAME_ENDED;
        return 100;
    }
    
    private int handleGameEnded() {
        Logger.info("Game has ended, preparing for next game...");
        
        // Reset mining flag for new game
        hasMinedThisGame = false;
        
        // Check if game start widget is visible and indicates new game
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        
        if (gameStartWidget != null && gameStartWidget.isVisible()) {
            // Check if new game has started (different text color)
            if (gameStartWidget.getTextColor() == 16439114) {
                Logger.info("New game has started! Moving to mining area to get ready");
                currentState = ScriptState.ENTER_MINING_AREA;
                return 100;
            }
        }
        
        // Game hasn't started yet, but prepare by moving to mining area
        Logger.info("Game ended, moving to mining area to get ready for next game");
        currentState = ScriptState.ENTER_MINING_AREA;
        return 100;
    }
    
    private int handleMovingToEnterRubble() {
        Logger.info("Moving to top rubble to enter mine...");
        
        // Look for entry rubble (ID 43724 at tile 3634, 9503)
        GameObject rubble = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == ENTRY_RUBBLE_ID &&
            obj.getTile().getX() == TOP_RUBBLE_X &&
            obj.getTile().getY() == TOP_RUBBLE_Y
        );
        
        if (rubble != null) {
            if (rubble.interact("Climb")) {
                Logger.info("Started climbing down to mine, waiting for animation to complete");
                Sleep.sleep(500, 800); // Give the animation time to start
                currentState = ScriptState.WAITING_FOR_CLIMB_ANIMATION;
                return 200;
            }
        } else {
            Logger.warn("Entry rubble (ID: " + ENTRY_RUBBLE_ID + ") not found at tile (" + TOP_RUBBLE_X + ", " + TOP_RUBBLE_Y + ")! Make sure you're near the mine entrance");
            return 200;
        }
        
        return 100;
    }
    
    private int handleMovingToExitRubble() {
        Logger.info("Moving to bottom rubble to exit mine...");
        
        // Look for bottom rubble
        GameObject rubble = GameObjects.closest(obj -> 
            obj != null && 
            obj.getID() == RUBBLE_ID &&
            obj.getTile().getX() == BOTTOM_RUBBLE_X &&
            obj.getTile().getY() == BOTTOM_RUBBLE_Y
        );
        
        if (rubble != null) {
            if (rubble.interact("Climb")) {
                Logger.info("Started climbing up from mine, waiting for animation to complete");
                Sleep.sleep(500, 800); // Give the animation time to start
                currentState = ScriptState.WAITING_FOR_CLIMB_ANIMATION;
                return 200;
            }
        } else {
            Logger.warn("Bottom rubble not found! Make sure you're in the mine area");
            return 200;
        }
        
        return 100;
    }
    
    private int handleWaitingForClimbAnimation() {
        Logger.info("Waiting for climb animation to complete...");
        
        // Check if player is still animating (climbing)
        if (Players.getLocal().isAnimating()) {
            Logger.info("Still climbing, waiting...");
            return 100;
        }
        
        // Animation complete, wait LONGER for the transition to fully settle
        // The climbing animation can take 2-3 seconds total, plus we need time to load the new area
        Logger.info("Climb animation complete, waiting for transition to settle...");
        Sleep.sleep(1500, 1600); // Increased from 1000-1500ms to 2000-2500ms
        
        // Double-check that we're still not animating
        if (Players.getLocal().isAnimating()) {
            Logger.info("Still animating after sleep, waiting more...");
            Sleep.sleep(200);
            return 100;
        }
        
        // Check if we're in mining area
        if (isInMiningArea()) {
            Logger.info("Successfully entered mining area");
            inMine = true;
            // Extra wait before mining to ensure area is fully loaded
            Sleep.sleep(300);
            currentState = ScriptState.MINING_FRAGMENTS;
        } else {
            Logger.info("Successfully exited mining area");
            inMine = false;
            // Extra wait before checking inventory
            Sleep.sleep(300);
            currentState = ScriptState.CHECKING_INVENTORY;
        }
        
        return 100;
    }
    
    private int handleEnterMiningArea() {
        Logger.info("Entering mining area...");
        
        // Check if game is still running and giant portal is available
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        boolean gameRunning = (gameStartWidget != null && gameStartWidget.isVisible() && 
                             gameStartWidget.getTextColor() == 16439114);
        
        if (gameRunning) {
            WidgetChild minePortalWidget = Widgets.getWidgetChild(GIANT_REMAINS_PORTAL_WIDGET_ID, GIANT_REMAINS_PORTAL_WIDGET_CHILD);
            if (minePortalWidget != null && minePortalWidget.isVisible()) {
                Logger.info("Game is running and giant portal is available! Going to giant portal instead of regular mining...");
                currentState = ScriptState.MOVING_TO_GIANT_REMAINS_PORTAL;
                return 100;
            }
        }
        
        // CRITICAL: Always check if we need uncharged cells before entering mine
        // We need at least 10 to have enough for a full game cycle
        int unchargedCellCount = Inventory.count(UNCHARGED_CELL);
        if (unchargedCellCount < 10) {
            Logger.info("Only have " + unchargedCellCount + " uncharged cells, need 10 before mining. Getting more...");
            currentState = ScriptState.GETTING_UNCHARGED_CELLS;
            return 100;
        }
        
        // Target tile for entering mining area (where the entry rubble is located)
        int targetX = 3633;
        int targetY = 9503;
        
        // Get current player position
        int currentX = Players.getLocal().getTile().getX();
        int currentY = Players.getLocal().getTile().getY();
        
        Logger.info("Current position: (" + currentX + ", " + currentY + "), Target: (" + targetX + ", " + targetY + ")");
        
        // Check if we're already at the target tile
        if (currentX == targetX && currentY == targetY) {
            Logger.info("Already at mining area entrance tile, need to click rubble to enter mine");
            currentState = ScriptState.MOVING_TO_ENTER_RUBBLE;
            return 100;
        }
        
        // Check if we're already in the mine using the proper mining area rectangle
        if (isInMiningArea()) {
            Logger.info("Already in mining area (X: " + currentX + ", Y: " + currentY + " within mining rectangle)");
            inMine = true;
            currentState = ScriptState.MINING_FRAGMENTS;
            return 100;
        }
        
        // Check if we're close enough to the entry tile (within 5 tiles)
        double distance = Math.sqrt(Math.pow(currentX - targetX, 2) + Math.pow(currentY - targetY, 2));
        if (distance > 5) {
            Logger.info("Too far from mining entry tile (" + distance + " tiles), walking to entry tile...");
            // Walk to the entry tile using proper Tile object
            Tile entryTile = new Tile(targetX, targetY, 0);
            if (Walking.walk(entryTile)) {
                Logger.info("Successfully initiated walk to entry tile");
                Sleep.sleep(300, 350); // Wait for movement
                return 100;
            } else {
                Logger.warn("Failed to walk to entry tile");
                return 100;
            }
        }
        
        // We're close enough to the entry tile, need to climb down rubble
        Logger.info("Close to mining entry tile, climbing down rubble to enter...");
        currentState = ScriptState.MOVING_TO_ENTER_RUBBLE;
        return 100;
    }
    
    private int handleExitMiningArea() {
        Logger.info("Exiting mining area...");
        
        // Target tile for exiting mining area
        int targetX = 3633;
        int targetY = 9503;
        
        // Get current player position
        int currentX = Players.getLocal().getTile().getX();
        int currentY = Players.getLocal().getTile().getY();
        
        Logger.info("Current position: (" + currentX + ", " + currentY + "), Target: (" + targetX + ", " + targetY + ")");
        
        // Check if we're already at the target tile
        if (currentX == targetX && currentY == targetY) {
            Logger.info("Already at mining area exit tile");
            inMine = false;
            currentState = ScriptState.CHECKING_INVENTORY;
            return 100;
        }
        
        // Check if we're in the mine (X > targetX means we're in the mine)
        if (currentX > targetX) {
            Logger.info("In mining area (X: " + currentX + " > " + targetX + "), climbing out...");
            currentState = ScriptState.MOVING_TO_EXIT_RUBBLE;
            return 100;
        }
        
        // We're outside but not at the right tile, move to it
        if (currentX < targetX || (currentX == targetX && currentY != targetY)) {
            Logger.info("Moving to exit tile...");
            // Find and interact with rubble to move to exit tile
            GameObject rubble = GameObjects.closest(obj -> 
                obj != null && 
                obj.getID() == RUBBLE_ID &&
                obj.hasAction("Climb")
            );
            
            if (rubble != null) {
                Logger.info("Found rubble, climbing to exit position...");
                if (rubble.interact("Climb")) {
                    Sleep.sleep(10, 20);
                    return 100;
                }
            } else {
                Logger.warn("No rubble found for exit movement");
                return 200;
            }
        }
        
        return 100;
    }
    
    private int handlePassiveMining() {
        // Check if we're actually in the mining area - if not, enter it
        if (!isInMiningArea()) {
            Logger.info("Not in mining area during passive mining, entering mining area...");
            currentState = ScriptState.ENTER_MINING_AREA;
            return 100;
        }
        
        // Check if game has started before continuing passive mining
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        if (gameStartWidget != null && gameStartWidget.isVisible()) {
            // Check if game has started (text color 16439114 indicates game start)
            if (gameStartWidget.getTextColor() != 16439114) {
                Logger.info("Game hasn't started yet during passive mining, stopping mining and waiting for game to begin...");
                currentState = ScriptState.EXIT_MINING_AREA;
                return 100;
            }
            
            // Check if game has ended (text color 52448 indicates game end)
            if (gameStartWidget.getTextColor() == 52448) {
                Logger.info("Game ended during passive mining, exiting mine and waiting for next game...");
                currentState = ScriptState.EXIT_MINING_AREA;
                return 100;
            }
        } else {
            Logger.info("Game start widget not visible during passive mining, stopping mining and waiting for game to begin...");
            currentState = ScriptState.EXIT_MINING_AREA;
            return 100;
        }
        
        // Check current fragment count
        int currentFragments = Inventory.count(GUARDIAN_FRAGMENT);
        
        // Check if we have enough fragments
        int targetFragments = getTargetFragments();
        if (currentFragments >= targetFragments) {
            Logger.info("Have enough fragments (" + currentFragments + "/" + targetFragments + "), exiting mine");
            currentState = ScriptState.EXIT_MINING_AREA;
            return 100;
        }
        
        // Just wait and watch the fragments accumulate
        return 300; // Check every 3 seconds
    }
    
    // Progress tracking for essence crafting
    private int essenceCraftingWaitTime = 0;
    private int lastFragmentCount = 0;
    private long lastProgressCheck = 0;
    
    // Cached pouch locations (scanned once at startup)
    private java.util.List<Integer> cachedPouchSlots = new java.util.ArrayList<>();
    private boolean pouchCacheInitialized = false;
    
    // Loop prevention for pouch emptying
    private int pouchEmptyingAttempts = 0;
    private static final int MAX_POUCH_EMPTYING_ATTEMPTS = 5;
    
    // Pouch filling cooldown to prevent excessive clicking
    private long lastPouchFillTime = 0;
    private static final long POUCH_FILL_COOLDOWN = 2000; // 2 seconds cooldown
    
    
    private int handleCraftingEssenceWait() {
        // Increment wait time counter
        essenceCraftingWaitTime++;
        
        // --- Variable declarations at the top ---
        WidgetChild gameStartWidget = Widgets.getWidgetChild(GAME_START_WIDGET_ID, GAME_START_WIDGET_CHILD);
        WidgetChild minePortalWidget = Widgets.getWidgetChild(GIANT_REMAINS_PORTAL_WIDGET_ID, GIANT_REMAINS_PORTAL_WIDGET_CHILD);
        int fragmentCount = Inventory.count(GUARDIAN_FRAGMENT);
        int essenceCount = Inventory.count(GUARDIAN_ESSENCE);
        
        // Get cached pouches and check their status
        java.util.List<Integer> cachedPouches = getCachedPouchSlots();
        boolean hasAnyEmptyPouch = false;
        boolean allPouchesFull = true;
        
        // Loop through all cached pouches to determine their state
        // hasAnyEmptyPouch: true if ANY pouch is empty (we should fill them)
        // allPouchesFull: true if ALL pouches are full (we should move on)
        for (int pouchSlot : cachedPouches) {
            if (isPouchEmpty(pouchSlot)) {
                hasAnyEmptyPouch = true;
                allPouchesFull = false;
            }
        }
        
        // If we have no pouches, both flags are false - we'll just wait for crafting to complete
        
        // --- Game State Checks ---
        // Check if game has ended while waiting for essence to be crafted
        if (gameStartWidget != null && gameStartWidget.isVisible() && gameStartWidget.getTextColor() == 52448) {
                Logger.info("Game ended while waiting for essence, going to game end...");
                currentState = ScriptState.GAME_ENDED;
                return 100;
        }
        

        if (minePortalWidget != null && minePortalWidget.isVisible() && essenceCount < 15 && !allPouchesFull) {
            Logger.info("✅ Giant remains portal detected while waiting for essence, transitioning to portal...");
            currentState = ScriptState.MOVING_TO_GIANT_REMAINS_PORTAL;
            return 100;
        }
        
        // Check if we still have fragments to craft with
        if (fragmentCount == 0) {
            Logger.info("No fragments left while crafting, moving to imbuing runes");
            currentState = ScriptState.MOVING_TO_ALTAR_GUARDIAN;
            return 100;
        }
        
        // --- Progress Tracking ---
        // Check every 20 loops (1 second) for changes
        if (essenceCraftingWaitTime % 20 == 0) {
            // Check if fragments are decreasing (crafting is happening)
            if (fragmentCount < lastFragmentCount) {
                Logger.info("✅ Progress detected: Fragments decreased from " + lastFragmentCount + " to " + fragmentCount + " (crafting in progress)");
                lastFragmentCount = fragmentCount;
                lastProgressCheck = System.currentTimeMillis();
            }
            // Check if we've been stuck for too long (5 seconds without progress)
            else if (System.currentTimeMillis() - lastProgressCheck > 5000) {
                long timeSinceLastProgress = System.currentTimeMillis() - lastProgressCheck;
                Logger.warn("⚠️ No progress detected for " + (timeSinceLastProgress / 1000) + " seconds! Restarting crafting process...");
                Logger.info("🔍 Debug: Current fragments: " + fragmentCount + ", Last fragments: " + lastFragmentCount + ", Wait time: " + essenceCraftingWaitTime);
                // Instead of trying to re-click workbench, just restart the crafting process
                currentState = ScriptState.CRAFTING_ESSENCE;
            return 100;
        }
        
            // Initialize progress tracking on first run
            if (lastProgressCheck == 0) {
                lastFragmentCount = fragmentCount;
                lastProgressCheck = System.currentTimeMillis();
                Logger.info("📊 Progress tracking initialized: " + fragmentCount + " fragments");
            }
        }
        
        // --- Inventory Management ---
        // Check if inventory is full and handle pouch filling
        // Logic: If inventory is full, we need to either:
        // 1. Fill pouches if any are empty (to make room for more essence)
        // 2. Move to imbuing if ALL pouches are full (can't fit more, craft is essentially done)
        // 3. Wait if no essence/no pouches (edge cases)
        if (Inventory.isFull()) {
            
            if (hasAnyEmptyPouch && essenceCount > 0) {
                // We have empty pouches and essence - fill them to make room for more essence
                int emptyCount = 0;
                for (int slot : cachedPouches) {
                    if (isPouchEmpty(slot)) emptyCount++;
                }
                // Filling pouches
                fillRunePouches();
                // After filling pouches, go back to crafting essence to restart the process
                currentState = ScriptState.CRAFTING_ESSENCE;
                return 100;
            } else if (allPouchesFull && cachedPouches.size() > 0) {
                // ALL pouches are full and inventory is full - we're done crafting, move to imbuing
                Logger.info("All " + cachedPouches.size() + " pouches are full and inventory is full, moving to imbuing runes");
                currentState = ScriptState.MOVING_TO_ALTAR_GUARDIAN;
                return 100;
            } else {
                // Edge case: No empty pouches but also no essence, or no pouches at all
                // Just wait for crafting to complete (may still have fragments to craft)
                Logger.info("Waiting for crafting to complete... (pouches full/no essence/no pouches)");
                return 50;
            }
        }
        
        // Still waiting for inventory to fill up
        return 50; // Check every 50ms for faster detection
    }

    private int handleRepairingPouches() {
        Logger.info("🔧 Repairing degraded rune pouches...");
        
        // Check repair attempt cooldown (but only if we're not in an active dialogue)
        boolean inDialogue = Dialogues.isProcessing();
        if (!inDialogue) {
            WidgetChild dialogWidget = Widgets.getWidgetChild(DIALOG_WIDGET_ID, DIALOG_CHILD_ID);
            if (dialogWidget != null && dialogWidget.isVisible()) {
                inDialogue = true; // We have a dialogue widget visible
            }
        }
        
        long currentTime = System.currentTimeMillis();
        if (!inDialogue && currentTime - lastRepairAttemptTime < REPAIR_ATTEMPT_COOLDOWN) {
            long remainingTime = (REPAIR_ATTEMPT_COOLDOWN - (currentTime - lastRepairAttemptTime)) / 1000;
            Logger.info("🔧 REPAIR COOLDOWN: " + remainingTime + " seconds remaining before next repair attempt");
            return 1000; // Wait 1 second before checking again
        }
        
        // Don't check if we still have degraded pouches during dialogue - let the dialogue complete first
        
        // Step 1: Check if we're in a dialogue or if dialogue widgets are visible
        Logger.info("🔧 DEBUG: Checking dialogue state...");
        if (Dialogues.isProcessing()) {
            Logger.info("🔧 In dialogue, handling dialogue options...");
            return handleRepairDialogue();
        }
        
        // Check if any of our dialogue widgets are visible (Dark Mage interface appeared)
        Logger.info("🔧 DEBUG: Checking for dialogue widgets...");
        WidgetChild dialogWidget = Widgets.getWidgetChild(DIALOG_WIDGET_ID, DIALOG_CHILD_ID);
        if (dialogWidget != null && dialogWidget.isVisible()) {
            Logger.info("🔧 Dark Mage dialogue interface detected, handling dialogue...");
            return handleRepairDialogue();
        } else {
            Logger.info("🔧 DEBUG: Dialog widget not visible (exists: " + (dialogWidget != null) + ")");
        }
        
        // Check for any other dialogue widgets that might be visible
        WidgetChild repairOptionWidget = Widgets.getWidgetChild(REPAIR_OPTION_WIDGET_ID, REPAIR_OPTION_CHILD_1, REPAIR_OPTION_CHILD_2);
        if (repairOptionWidget != null && repairOptionWidget.isVisible()) {
            Logger.info("🔧 Repair option dialogue detected, handling dialogue...");
            return handleRepairDialogue();
        }
        
        WidgetChild continueWidget2 = Widgets.getWidgetChild(CONTINUE_WIDGET_2_ID, CONTINUE_WIDGET_2_CHILD_ID);
        if (continueWidget2 != null && continueWidget2.isVisible()) {
            Logger.info("🔧 Continue dialogue detected, handling dialogue...");
            return handleRepairDialogue();
        }
        
        WidgetChild continueWidget = Widgets.getWidgetChild(CONTINUE_WIDGET_ID, CONTINUE_CHILD_ID);
        if (continueWidget != null && continueWidget.isVisible()) {
            Logger.info("🔧 Continue dialogue detected, handling dialogue...");
            return handleRepairDialogue();
        }
        
        // Step 2: Open spellbook and cast NPC Contact spell
        Logger.info("🔧 Opening spellbook and casting NPC Contact spell...");
        
        // First, try to find and click the spellbook tab
        Logger.info("🔧 DEBUG: Looking for spellbook tab (161, 65)...");
        WidgetChild spellbookTab = Widgets.getWidgetChild(161, 65); // Spellbook tab
        if (spellbookTab != null && spellbookTab.isVisible()) {
            Logger.info("🔧 Found spellbook tab, clicking to open...");
            if (spellbookTab.interact()) {
                Logger.info("🔧 Clicked spellbook tab, waiting for spellbook to open...");
                Sleep.sleep(2000, 3000); // Wait for spellbook to open
            } else {
                Logger.warn("🔧 Failed to click spellbook tab");
                return 200;
            }
        } else {
            Logger.warn("🔧 Spellbook tab not found or not visible (exists: " + (spellbookTab != null) + ")");
            Logger.info("🔧 Make sure you're in the game and not in a cutscene");
            return 2000;
        }
        
        // Now try to find and click the NPC Contact spell widget
        Logger.info("🔧 DEBUG: Looking for NPC Contact spell widget (218, 108)...");
        WidgetChild npcContactWidget = Widgets.getWidgetChild(218, 108);
        if (npcContactWidget != null && npcContactWidget.isVisible()) {
            Logger.info("🔧 Found NPC Contact spell widget, clicking to cast...");
            if (npcContactWidget.interact("Cast")) {
                Logger.info("🔧 NPC Contact spell cast successfully, waiting for dialogue...");
                Sleep.sleep(5000, 6000); // Wait 5-6 seconds for dialogue to appear
                return 200;
            } else {
                Logger.warn("🔧 Failed to click NPC Contact spell widget");
                return 200;
            }
        } else {
            Logger.warn("🔧 NPC Contact spell widget not found or not visible (exists: " + (npcContactWidget != null) + ")");
            Logger.info("🔧 Make sure you have the Lunar Spellbook open and active");
            return 2000;
        }
    }
        
    /**
     * Handle dialogue options for pouch repair
     */
    private int handleRepairDialogue() {
        Logger.info("🔧 Handling dialogue for pouch repair...");
        
        // Debug: Log all visible dialogue widgets
        Logger.info("🔧 DEBUG: Checking all dialogue widgets...");
        WidgetChild repairOptionWidget = Widgets.getWidgetChild(REPAIR_OPTION_WIDGET_ID, REPAIR_OPTION_CHILD_1, REPAIR_OPTION_CHILD_2);
        WidgetChild continueWidget2 = Widgets.getWidgetChild(CONTINUE_WIDGET_2_ID, CONTINUE_WIDGET_2_CHILD_ID);
        WidgetChild continueWidget = Widgets.getWidgetChild(CONTINUE_WIDGET_ID, CONTINUE_CHILD_ID);
        WidgetChild dialogWidget = Widgets.getWidgetChild(DIALOG_WIDGET_ID, DIALOG_CHILD_ID);
        
        Logger.info("🔧 DEBUG: Repair option widget - exists: " + (repairOptionWidget != null) + ", visible: " + (repairOptionWidget != null && repairOptionWidget.isVisible()));
        Logger.info("🔧 DEBUG: Continue widget 2 (217,5) - exists: " + (continueWidget2 != null) + ", visible: " + (continueWidget2 != null && continueWidget2.isVisible()));
        Logger.info("🔧 DEBUG: Continue widget (231,5) - exists: " + (continueWidget != null) + ", visible: " + (continueWidget != null && continueWidget.isVisible()));
        Logger.info("🔧 DEBUG: Dialog widget (75) - exists: " + (dialogWidget != null) + ", visible: " + (dialogWidget != null && dialogWidget.isVisible()));
        
        // Priority 1: Check for "Can you repair my pouches?" dialog option
        if (repairOptionWidget != null && repairOptionWidget.isVisible()) {
            Logger.info("🔧 'Can you repair my pouches?' option found, clicking to request repair...");
            if (repairOptionWidget.interact()) {
                Logger.info("🔧 Successfully clicked repair option, waiting for dialogue to appear...");
                
                // Set repair cooldown (but don't reset performance tracking yet - wait for actual repair completion)
                Logger.info("🔧 REPAIR REQUESTED: Setting repair cooldown...");
                lastRepairAttemptTime = System.currentTimeMillis();
                
                Sleep.sleep(1000, 2000); // Wait for dialogue to appear
                // Don't return here - continue to check for continue buttons in the same iteration
            } else {
                Logger.warn("🔧 Failed to click repair option widget");
                return 200;
            }
        }
        
        // Priority 2: Explicit repair confirmation text (231, 6)
        // "Fine. A simple transfiguration spell should resolve things for you."
        WidgetChild repairConfirmText = Widgets.getWidgetChild(231, 6);
        if (repairConfirmText != null && repairConfirmText.isVisible()) {
            String txt = repairConfirmText.getText();
            if (txt != null && txt.toLowerCase().contains("simple transfiguration spell")) {
                Logger.info("🔧 REPAIR COMPLETE: Confirmation text detected, finalizing repair and returning to mining...");
                pouchNeedsRepair = false;
                // Click inventory tab before leaving dialogue
                WidgetChild inventoryTab = Widgets.getWidgetChild(161, 62);
                if (inventoryTab != null && inventoryTab.isVisible()) {
                    inventoryTab.interact();
                }
                currentState = ScriptState.MINING_FRAGMENTS;
                return 200;
            }
        }

        // Priority 3: Check for first "Click here to continue" widget (217, 5)
        if (continueWidget2 != null && continueWidget2.isVisible()) {
            Logger.info("🔧 First 'Click here to continue' widget (217, 5) found, clicking to continue...");
            if (continueWidget2.interact()) {
                Logger.info("🔧 Successfully clicked first continue, checking if repair is complete...");
                Sleep.sleep(1000, 2000);
                
                // Check if this was the final dialogue step (repair complete)
                if (!Dialogues.isProcessing() && !isRepairDialogueVisible()) {
                    Logger.info("🔧 REPAIR COMPLETE: Dialogue finished, completing repair process...");
                    completeRepairProcess();
                    return 200;
                }
                return 200;
            } else {
                Logger.warn("🔧 Failed to click first continue widget");
                return 200;
            }
        }
        
        // Priority 4: Check for second "Click here to continue" widget (231, 5)
        if (continueWidget != null && continueWidget.isVisible()) {
            Logger.info("🔧 Second 'Click here to continue' widget (231, 5) found, clicking to continue...");
            if (continueWidget.interact()) {
                Logger.info("🔧 Successfully clicked second continue, checking if repair is complete...");
                Sleep.sleep(1000, 2000);
                
                // Check if this was the final dialogue step (repair complete)
                if (!Dialogues.isProcessing() && !isRepairDialogueVisible()) {
                    Logger.info("🔧 REPAIR COMPLETE: Dialogue finished, completing repair process...");
                    completeRepairProcess();
                    return 200;
                }
                return 200;
            } else {
                Logger.warn("🔧 Failed to click second continue widget");
                return 200;
            }
        }
        
        // Priority 4: Check for "Can I have a new essence pouch?" message (no pouches to repair)
        WidgetChild newPouchWidget = Widgets.getWidgetChild(219, 1, 2);
        if (newPouchWidget != null && newPouchWidget.isVisible()) {
            String widgetText = newPouchWidget.getText();
            if (widgetText != null && widgetText.toLowerCase().contains("can i have a new essence pouch")) {
                Logger.info("🔧 NO REPAIR NEEDED: Dark Mage says 'Can I have a new essence pouch?' - no pouches need repair!");
                Logger.info("🔧 REPAIR RESET: Clearing pouch repair flag since no repair is needed");
                pouchNeedsRepair = false;
                
                // Click inventory tab and return to mining
                Logger.info("🔧 INVENTORY TAB: Clicking inventory tab after confirming no repair needed...");
                WidgetChild inventoryTab = Widgets.getWidgetChild(161, 62);
                if (inventoryTab != null && inventoryTab.isVisible()) {
                    if (inventoryTab.interact()) {
                        Logger.info("🔧 INVENTORY TAB: Successfully clicked inventory tab");
                    } else {
                        Logger.warn("🔧 INVENTORY TAB: Failed to click inventory tab");
                    }
                } else {
                    Logger.warn("🔧 INVENTORY TAB: Inventory tab not found or not visible");
                }
                
                Logger.info("🔧 RETURNING TO MINING: No repair needed, going back to mining state...");
                currentState = ScriptState.MINING_FRAGMENTS;
                return 200;
            }
        }
        
        // Priority 5: Check if the NPC Contact dialog widget is visible (initial dialog after spell cast)
        if (dialogWidget != null && dialogWidget.isVisible()) {
            Logger.info("🔧 NPC Contact dialog widget found, clicking to talk to NPC...");
            if (dialogWidget.interact()) {
                Logger.info("🔧 Successfully clicked NPC Contact dialog, waiting for next step...");
                Sleep.sleep(1000, 2000);
                return 200;
            } else {
                Logger.warn("🔧 Failed to click NPC Contact dialog widget");
                return 200;
            }
        }
        
        // Priority 5: Check if we can continue the dialogue (general continue)
        if (Dialogues.canContinue()) {
            Logger.info("🔧 Continuing dialogue...");
            Dialogues.continueDialogue();
            return 200;
        }
        
        // If no widgets found, check if repair is complete
        // if (!hasDegradedPouches()) {
        //     Logger.info("🔧 All pouches have been repaired! Returning to normal flow...");
        //     currentState = ScriptState.WAITING_FOR_GAME_START;
        //     return 100;
        // }
        
        // Check if we're still in dialogue but no specific widgets found
        if (Dialogues.isProcessing()) {
            Logger.info("🔧 Still in dialogue, waiting for next step...");
            return 200;
        }
        
        Logger.info("🔧 No dialog widgets found, waiting...");
        return 200;
    }

    @Override
    public void onPaint(Graphics2D g) {
        if (!started) {
            return;
        }

        // Paint background
        g.setColor(new Color(0, 0, 0, 180));
        g.fillRect(10, 10, 350, 80);
        
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.BOLD, 14));
        g.drawString("Guardians of the Rift - State: " + currentState, 15, 30);
        
        // Show selected rune category
        if (runeSelectionComplete) {
            g.setColor(Color.YELLOW);
            g.setFont(new Font("Arial", Font.BOLD, 12));
            g.drawString("Selected Category: " + selectedRuneCategory, 15, 50);
            g.drawString("RC Level: " + playerRunecraftingLevel, 15, 70);
        } else {
            g.setColor(Color.ORANGE);
            g.setFont(new Font("Arial", Font.BOLD, 12));
            g.drawString("Selecting rune category...", 15, 50);
        }
    }

    private String formatTime(long ms) {
        long s = ms / 1000;
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        return String.format("%02d:%02d:%02d", h, m, sec);
    }

    @Override
    public void onExit() {
        // Calculate final XP statistics
        int finalRunecraftingXp = Skills.getExperience(Skill.RUNECRAFTING);
        int totalRunecraftingXpGained = finalRunecraftingXp - startRunecraftingXp;
        long totalRuntime = System.currentTimeMillis() - startTime;
        
        Logger.info("Guardians of the Rift stopped!");
        Logger.info("=== FINAL STATISTICS ===");
        Logger.info("Total fragments mined: " + fragmentsMined);
        Logger.info("Total essence crafted: " + essenceCrafted);
        Logger.info("Total runes imbued: " + runesImbued);
        Logger.info("Total rifts contributed: " + riftsContributed);
        Logger.info("Total games played: " + gamesPlayed);
        Logger.info("Runecrafting XP gained: " + totalRunecraftingXpGained);
        Logger.info("Total runtime: " + formatTime(totalRuntime));
        
        if (totalRuntime > 0 && totalRunecraftingXpGained > 0) {
            long xpPerHour = (totalRunecraftingXpGained * 3600000L) / totalRuntime;
            Logger.info("Runecrafting XP per hour: " + xpPerHour);
        }
    }
    
    /**
     * Fires for ANY chat message (game, public, system, etc.)
     */
    @Override
    public void onMessage(Message msg) {
        String text = msg.getMessage();
        
        // Check for pouch decay message
        if (text != null && text.toLowerCase().contains("your pouch has decayed through use")) {
            Logger.info("🔧 POUCH DECAY DETECTED: Chat message indicates pouch needs repair!");
            Logger.info("🔧 DECAY MESSAGE: '" + text + "'");
            pouchNeedsRepair = true;
            return;
        }
        
        // Check for Guardians of the Rift-related messages
        if (text != null) {
            if (text.contains("You mine") && text.contains("fragment")) {
                Logger.info("Successfully mined guardian fragments!");
                fragmentsMined++;
            }
            
            if (text.contains("You craft") && text.contains("essence")) {
                Logger.info("Successfully crafted guardian essence!");
                essenceCrafted++;
            }
            
            if (text.contains("You imbue") && text.contains("rune")) {
                Logger.info("Successfully imbued runes!");
                runesImbued++;
            }
            
            if (text.contains("You contribute") && text.contains("Great Guardian")) {
                Logger.info("Successfully contributed to Great Guardian!");
                riftsContributed++;
            }
            
            if (text.contains("The rift is closing")) {
                Logger.info("Rift is closing, game ending soon");
                gamesPlayed++;
            }
        }
    }
    
    /**
     * Fires only for GAME/system messages
     */
    @Override
    public void onGameMessage(Message msg) {
        String text = msg.getMessage();
        
        // Check for Guardians of the Rift-related messages
        if (text != null) {
            if (text.contains("You mine") && text.contains("fragment")) {
                Logger.info("Successfully mined guardian fragments!");
                fragmentsMined++;
            }
            
            if (text.contains("You craft") && text.contains("essence")) {
                Logger.info("Successfully crafted guardian essence!");
                essenceCrafted++;
            }
            
            if (text.contains("You imbue") && text.contains("rune")) {
                Logger.info("Successfully imbued runes!");
                runesImbued++;
            }
            
            if (text.contains("You contribute") && text.contains("Great Guardian")) {
                Logger.info("Successfully contributed to Great Guardian!");
                riftsContributed++;
            }
            
            if (text.contains("The rift is closing")) {
                Logger.info("Rift is closing, game ending soon");
                gamesPlayed++;
            }
        }
    }
    
    /**
     * Fires only for public player chat (not needed for runecrafting detection)
     */
    @Override
    public void onPlayerMessage(Message msg) {
        // We don't need to parse runecrafting messages from player chat
    }
    
    /**
     * Get the required Runecrafting level for a given Guardian portal
     */
    private int getGuardianLevelRequirement(int guardianId) {
        switch (guardianId) {
            // Elemental runes
            case GUARDIAN_OF_AIR_ID: return AIR_RUNE_LEVEL;
            case GUARDIAN_OF_WATER_ID: return WATER_RUNE_LEVEL;
            case GUARDIAN_OF_EARTH_ID: return EARTH_RUNE_LEVEL;
            case GUARDIAN_OF_FIRE_ID: return FIRE_RUNE_LEVEL;
            
            // Catalytic runes
            case GUARDIAN_OF_MIND_ID: return MIND_RUNE_LEVEL;
            case GUARDIAN_OF_BODY_ID: return BODY_RUNE_LEVEL;
            case GUARDIAN_OF_COSMIC_ID: return COSMIC_RUNE_LEVEL;
            case GUARDIAN_OF_CHAOS_ID: return CHAOS_RUNE_LEVEL;
            case GUARDIAN_OF_NATURE_ID: return NATURE_RUNE_LEVEL;
            case GUARDIAN_OF_LAW_ID: return LAW_RUNE_LEVEL;
            case GUARDIAN_OF_DEATH_ID: return DEATH_RUNE_LEVEL;
            case GUARDIAN_OF_BLOOD_ID: return BLOOD_RUNE_LEVEL;
            
            default: return 1; // Safe default
        }
    }
    
    /**
     * Check if we have any guardian stones in inventory (flexible check for any variation of the name)
     */
    private int getGuardianStoneCount() {
        return Inventory.count(item -> item != null && 
            item.getName().toLowerCase().contains("guardian") && 
            item.getName().toLowerCase().contains("stone"));
    }
    
    /**
     * Check if any repair dialogue widgets are visible
     */
    private boolean isRepairDialogueVisible() {
        // Check for repair option widget
        WidgetChild repairOptionWidget = Widgets.getWidgetChild(REPAIR_OPTION_WIDGET_ID, REPAIR_OPTION_CHILD_1, REPAIR_OPTION_CHILD_2);
        if (repairOptionWidget != null && repairOptionWidget.isVisible()) {
            return true;
        }
        
        // Check for continue widgets
        WidgetChild continueWidget2 = Widgets.getWidgetChild(CONTINUE_WIDGET_2_ID, CONTINUE_WIDGET_2_CHILD_ID);
        if (continueWidget2 != null && continueWidget2.isVisible()) {
            return true;
        }
        
        WidgetChild continueWidget = Widgets.getWidgetChild(CONTINUE_WIDGET_ID, CONTINUE_CHILD_ID);
        if (continueWidget != null && continueWidget.isVisible()) {
            return true;
        }
        
        // Check for main dialogue widget
        WidgetChild dialogWidget = Widgets.getWidgetChild(DIALOG_WIDGET_ID, DIALOG_CHILD_ID);
        if (dialogWidget != null && dialogWidget.isVisible()) {
            return true;
        }
        
        return false;
    }
    
    /**
     * Complete the repair process after dialogue is finished
     */
    private void completeRepairProcess() {
        Logger.info("🔧 REPAIR VERIFICATION: Resetting performance tracking after repair...");
        // Reset pouch repair flag after successful repair
        resetPouchRepairFlag();
        
        // Click inventory tab to ensure pouch interactions work properly
        Logger.info("🔧 INVENTORY TAB: Clicking inventory tab after repair...");
        WidgetChild inventoryTab = Widgets.getWidgetChild(161, 62);
        if (inventoryTab != null && inventoryTab.isVisible()) {
            if (inventoryTab.interact()) {
                Logger.info("🔧 INVENTORY TAB: Successfully clicked inventory tab");
            } else {
                Logger.warn("🔧 INVENTORY TAB: Failed to click inventory tab");
            }
        } else {
            Logger.warn("🔧 INVENTORY TAB: Inventory tab not found or not visible");
        }
        
        // Reset pouch repair flag after successful repair
        Logger.info("🔧 REPAIR RESET: Clearing pouch repair flag after successful repair");
        pouchNeedsRepair = false;
        
        Logger.info("🔧 REPAIR COMPLETE: Returning to mining state...");
        currentState = ScriptState.MINING_FRAGMENTS;
    }
}

/**
 * GUI for rune category selection
 * This class is for: Allowing players to select their preferred rune category (Elemental, Catalytic, or Combination)
 * Interacts with: The main script to provide user input for rune category selection
 */
class RuneSelectionGUI extends JFrame {
    private JComboBox<String> runeComboBox;
    private JButton confirmButton;
    private String selectedRune;
    private boolean confirmed = false;
    
    public RuneSelectionGUI(int playerLevel) {
        setTitle("🎯 Guardians of the Rift - Rune Selection");
        setSize(400, 250);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setAlwaysOnTop(true);
        setResizable(false);
        setLayout(new BorderLayout());
        
        // Title panel
        JPanel titlePanel = new JPanel();
        titlePanel.setBackground(new Color(40, 40, 40));
        JLabel titleLabel = new JLabel("Select Your Rune Category");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("Arial", Font.BOLD, 16));
        titlePanel.add(titleLabel);
        add(titlePanel, BorderLayout.NORTH);
        
        // Main panel
        JPanel mainPanel = new JPanel();
        mainPanel.setLayout(new BoxLayout(mainPanel, BoxLayout.Y_AXIS));
        mainPanel.setBackground(new Color(50, 50, 50));
        mainPanel.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        
        // Level info
        JLabel levelLabel = new JLabel("Your Runecrafting Level: " + playerLevel);
        levelLabel.setForeground(Color.YELLOW);
        levelLabel.setFont(new Font("Arial", Font.BOLD, 12));
        mainPanel.add(levelLabel);
        mainPanel.add(Box.createVerticalStrut(10));
        
        // Rune selection label
        JLabel selectLabel = new JLabel("Choose your preferred rune category:");
        selectLabel.setForeground(Color.WHITE);
        selectLabel.setFont(new Font("Arial", Font.PLAIN, 12));
        mainPanel.add(selectLabel);
        mainPanel.add(Box.createVerticalStrut(10));
        
        // Combo box with available options
        java.util.Vector<String> runeOptions = new java.util.Vector<>();
        runeOptions.add("Elemental (Air, Water, Earth, Fire)");
        if (playerLevel >= 2) {
            runeOptions.add("Catalytic (Mind, Body, Cosmic, Chaos, Nature, Law, Death, Blood)");
        }
        if (playerLevel >= 1) {
            runeOptions.add("Combination (Lava, Steam, Mist, Dust, Smoke, Mud) - Placeholder");
        }
        
        runeComboBox = new JComboBox<>(runeOptions);
        runeComboBox.setBackground(new Color(100, 100, 100));
        runeComboBox.setForeground(Color.WHITE);
        runeComboBox.setFont(new Font("Arial", Font.PLAIN, 11));
        mainPanel.add(runeComboBox);
        mainPanel.add(Box.createVerticalStrut(20));
        
        add(mainPanel, BorderLayout.CENTER);
        
        // Button panel
        JPanel buttonPanel = new JPanel();
        buttonPanel.setBackground(new Color(40, 40, 40));
        
        confirmButton = new JButton("Confirm Selection");
        confirmButton.setBackground(new Color(0, 150, 0));
        confirmButton.setForeground(Color.WHITE);
        confirmButton.setFont(new Font("Arial", Font.BOLD, 12));
        confirmButton.setPreferredSize(new Dimension(150, 40));
        
        confirmButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                String selected = (String) runeComboBox.getSelectedItem();
                if (selected != null) {
                    // Extract just the category name
                    if (selected.contains("Elemental")) {
                        selectedRune = "Elemental";
                    } else if (selected.contains("Catalytic")) {
                        selectedRune = "Catalytic";
                    } else if (selected.contains("Combination")) {
                        selectedRune = "Combination";
                    }
                    confirmed = true;
                    dispose();
                }
            }
        });
        
        buttonPanel.add(confirmButton);
        add(buttonPanel, BorderLayout.SOUTH);
    }
    
    public String getSelectedRune() {
        return selectedRune;
    }
    
    public boolean isConfirmed() {
        return confirmed;
    }
}
