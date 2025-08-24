// GEDynamicAlcher.java
// This script automatically casts high alchemy on profitable items, manages supplies via the Grand Exchange (G.E.), and integrates with an external API to select the most profitable items. It will:
// 1. Cast high alchemy on items in the inventory.
// 2. Purchase nature runes from the G.E. when out of runes.
// 3. Purchase alchable items from the G.E. when out of items.
// 4. Move the current item to be alched into the 13th inventory slot for easy alching.
// 5. Connect to an external API to fetch the most profitable items to alch.
// 6. Cycle through high-profit items, respecting their G.E. buy limits.
//
// Interacts with: DreamBot API, Grand Exchange, external profitability API.
// Add this file to the README structure under scripts.

package com.dreambot.scripts;

import org.dreambot.api.methods.container.impl.Inventory;
import org.dreambot.api.methods.world.Worlds;
import org.dreambot.api.script.AbstractScript;
import org.dreambot.api.script.Category;
import org.dreambot.api.script.ScriptManifest;
import org.dreambot.api.utilities.Logger;
import org.dreambot.api.methods.magic.Magic;
import org.dreambot.api.methods.magic.Normal;
import org.dreambot.api.wrappers.items.Item;
import org.dreambot.api.utilities.Sleep;
import org.dreambot.api.utilities.AccountManager;
import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Random;
import org.dreambot.api.methods.skills.Skill;
import org.dreambot.api.methods.skills.Skills;
import java.util.HashMap;
import java.util.Map;
import org.dreambot.api.methods.grandexchange.GrandExchange;
import org.dreambot.api.methods.grandexchange.LivePrices;
import org.dreambot.api.methods.grandexchange.Status;
import org.dreambot.api.methods.grandexchange.GrandExchangeItem;
import java.io.*;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Set;
import java.util.HashSet;

/**
 * Automatically casts high alchemy on profitable items, manages supplies via the Grand Exchange, and integrates with an external API for item selection.
 *
 * @author Your Name
 * @version 1.0
 */
@ScriptManifest(
    name = "GEDynamicAlcher",
    description = "Automatically casts high alchemy on profitable items, manages supplies via the Grand Exchange, and integrates with an external API for item selection.",
    author = "2d",
    version = 2.0,
    category = Category.MAGIC
)
public class GEDynamicAlcher extends AbstractScript {

    private volatile boolean started = false;
    private final Random random = new Random();
    private int startMagicLevel = 0;
    private int startMagicXP = 0;
    private long startTime = 0;
    private Map<String, Integer> itemPurchasePrices = new HashMap<>(); // item name -> price
    private Map<String, Boolean> itemSkip = new HashMap<>(); // item name -> skip
    private Map<String, Integer> itemAlchCount = new HashMap<>(); // item name -> alched count
    

    
    // G.E. Purchase tracking
    private Map<String, PurchaseHistory> itemPurchaseHistory = new HashMap<>(); // item name -> purchase history
    private static final String PURCHASE_HISTORY_DIR = "GEDynamicAlcher";
    private static final String PURCHASE_HISTORY_FILE_PREFIX = "purchase_history_";
    private static final long FOUR_HOURS_MS = 4 * 60 * 60 * 1000; // 4 hours in milliseconds
    private String currentAccountName = ""; // Current account name for file separation
    
    /**
     * Gets the current account name for file separation
     */
    private String getCurrentAccountName() {
        if (currentAccountName.isEmpty()) {
            // Try to get the account nickname from DreamBot's AccountManager
            try {
                String accountNickname = AccountManager.getAccountNickname();
                if (accountNickname != null && !accountNickname.isEmpty()) {
                    currentAccountName = accountNickname;
                    Logger.info("Using DreamBot account nickname: " + currentAccountName);
                } else {
                    // Fallback to account hash if nickname is not available
                    String accountHash = AccountManager.getAccountHash();
                    if (accountHash != null && !accountHash.isEmpty()) {
                        currentAccountName = "hash_" + accountHash;
                        Logger.info("Using DreamBot account hash: " + currentAccountName);
                    } else {
                        // Final fallback to timestamp-based approach
                        currentAccountName = "account_" + System.currentTimeMillis();
                        Logger.warn("Could not get DreamBot account info, using timestamp-based identifier: " + currentAccountName);
                    }
                }
            } catch (Exception e) {
                // Fallback to timestamp-based approach if AccountManager fails
                currentAccountName = "account_" + System.currentTimeMillis();
                Logger.warn("Error getting DreamBot account info: " + e.getMessage() + ", using timestamp-based identifier: " + currentAccountName);
            }
        }
        return currentAccountName;
    }
    
    /**
     * Gets the account-specific purchase history filename
     */
    private String getPurchaseHistoryFilename() {
        return PURCHASE_HISTORY_FILE_PREFIX + getCurrentAccountName() + ".txt";
    }
    
    /**
     * Gets the DreamBot scripts directory path
     */
    private String getDreamBotScriptsDirectory() {
        String userHome = System.getProperty("user.home");
        String os = System.getProperty("os.name").toLowerCase();
        
        if (os.contains("win")) {
            // Windows: C:\Users\[USER]\DreamBot\Scripts
            return userHome + "\\DreamBot\\Scripts";
        } else if (os.contains("mac")) {
            // macOS: ~/DreamBot/Scripts
            return userHome + "/DreamBot/Scripts";
        } else {
            // Linux: ~/DreamBot/Scripts
            return userHome + "/DreamBot/Scripts";
        }
    }
    
    // Purchase tracking improvements
    private long lastPurchaseHistorySave = 0;
    private static final long PURCHASE_HISTORY_SAVE_INTERVAL = 5 * 60 * 1000; // Save every 5 minutes
    private Map<String, PendingOffer> pendingOffers = new HashMap<>(); // Track pending offers
    private Map<String, Integer> inventoryBeforeCollection = new HashMap<>(); // Track inventory before collecting items
    private long lastPendingOfferCleanup = 0;
    private static final long PENDING_OFFER_CLEANUP_INTERVAL = 10 * 60 * 1000; // Cleanup every 10 minutes
    private long lastFileCleanup = 0;
    private static final long FILE_CLEANUP_INTERVAL = 30 * 1000; // Cleanup file every 30 seconds (for testing)
    
    // Removed: API Price tracking - using manual prices only
    private Map<String, Boolean> itemEligibleForPurchase = new HashMap<>(); // item name -> can buy (not at buy limit)
    
    // Nature rune cost tracking
    private int natureRuneHighPrice = 101; // Default high price for nature runes (will be updated from LivePrices)
    private long lastNatureRuneRestockAttempt = 0; // Track last nature rune restock attempt
    private static final long NATURE_RUNE_RESTOCK_COOLDOWN = 5 * 1000; // 5 seconds cooldown between restock attempts
    
    // Item Database - All profitable alching items with high-alch values and buy limits
    /**
     * Represents item data for alching items
     */
    private static class ItemData {
        public final String name;
        public final int highAlchValue;
        public final int buyLimit;
        public final int maxProfit; // Maximum profit target for this item
        public final boolean members;
        
        public ItemData(String name, int highAlchValue, int buyLimit, int maxProfit, boolean members) {
            this.name = name;
            this.highAlchValue = highAlchValue;
            this.buyLimit = buyLimit;
            this.maxProfit = maxProfit;
            this.members = members;
        }
    }
    
    private static final Map<String, ItemData> ITEM_DATABASE = new HashMap<>();
    
    static {
        // Rune items (70 buy limit) - F2P
        ITEM_DATABASE.put("Rune battleaxe", new ItemData("Rune battleaxe", 24960, 70, 500, false));
        ITEM_DATABASE.put("Rune 2h sword", new ItemData("Rune 2h sword", 38400, 70, 400, false));
        ITEM_DATABASE.put("Rune full helm", new ItemData("Rune full helm", 21120, 70, 700, false));
        ITEM_DATABASE.put("Rune longsword", new ItemData("Rune longsword", 19200, 70, 600, false));
        ITEM_DATABASE.put("Rune dagger", new ItemData("Rune dagger", 4800, 70, 400, false));
        ITEM_DATABASE.put("Rune scimitar", new ItemData("Rune scimitar", 15360, 70, 700, false));
        ITEM_DATABASE.put("Rune kiteshield", new ItemData("Rune kiteshield", 32640, 70, 700, false));
        ITEM_DATABASE.put("Rune sq shield", new ItemData("Rune sq shield", 23040, 70, 700, false));
        ITEM_DATABASE.put("Rune med helm", new ItemData("Rune med helm", 11520, 70, 500, false));
        ITEM_DATABASE.put("Rune chainbody", new ItemData("Rune chainbody", 30000, 70, 500, false));
        ITEM_DATABASE.put("Rune plateskirt", new ItemData("Rune plateskirt", 38400, 70, 500, false));
        ITEM_DATABASE.put("Rune platebody", new ItemData("Rune platebody", 39000, 70, 800, false));
        ITEM_DATABASE.put("Rune platelegs", new ItemData("Rune platelegs", 38400, 70, 800, false));
        ITEM_DATABASE.put("Rune axe", new ItemData("Rune axe", 7680, 40, 500, false));
        ITEM_DATABASE.put("Rune pickaxe", new ItemData("Rune pickaxe", 19200, 40, 500, false));
        ITEM_DATABASE.put("Rune mace", new ItemData("Rune mace", 8640, 70, 500, false));
        ITEM_DATABASE.put("Rune warhammer", new ItemData("Rune warhammer", 24900, 70, 400, false));
        ITEM_DATABASE.put("Rune sword", new ItemData("Rune sword", 12480, 70, 400, false));
        // Adamant items (125 buy limit) - F2P
        ITEM_DATABASE.put("Adamant kiteshield", new ItemData("Adamant kiteshield", 3264, 125, 500, false));
        ITEM_DATABASE.put("Adamant longsword", new ItemData("Adamant longsword", 1920, 125, 500, false));
        ITEM_DATABASE.put("Adamant full helm", new ItemData("Adamant full helm", 2112, 125, 500, false));
        ITEM_DATABASE.put("Adamant platebody", new ItemData("Adamant platebody", 9984, 125, 600, false));
        ITEM_DATABASE.put("Adamant platelegs", new ItemData("Adamant platelegs", 3840, 125, 500, false));
        ITEM_DATABASE.put("Adamant battleaxe", new ItemData("Adamant battleaxe", 2496, 125, 500, false));
        // Mithril items (125 buy limit) - F2P
        ITEM_DATABASE.put("Mithril chainbody", new ItemData("Mithril chainbody", 1170, 125, 500, false));
        ITEM_DATABASE.put("Mithril platebody", new ItemData("Mithril platebody", 3120, 125, 500, false));
        ITEM_DATABASE.put("Mithril pickaxe", new ItemData("Mithril pickaxe", 780, 40, 500, false));
        ITEM_DATABASE.put("Mithril 2h sword", new ItemData("Mithril 2h sword", 1560, 125, 500, false));
        ITEM_DATABASE.put("Mithril platelegs", new ItemData("Mithril platelegs", 1560, 125, 500, false));
        // Dragonhide items (125 buy limit) - F2P
        ITEM_DATABASE.put("Green d'hide body", new ItemData("Green d'hide body", 4680, 125, 500, false));
        ITEM_DATABASE.put("Green d'hide chaps", new ItemData("Green d'hide chaps", 2340, 125, 500, false));
        ITEM_DATABASE.put("Green d'hide vambraces", new ItemData("Green d'hide vambraces", 1500, 125, 500, false));
        
        // Members items from image data (excluding contracts) - Alphabetically ordered
        ITEM_DATABASE.put("Ancient staff", new ItemData("Ancient staff", 60000, 70, 1000, true));
        ITEM_DATABASE.put("Black d'hide body", new ItemData("Black d'hide body", 8088, 70, 1000, true));
        ITEM_DATABASE.put("Black d'hide vambraces", new ItemData("Black d'hide vambraces", 2592, 70, 500, true));
        ITEM_DATABASE.put("Blue d'hide body", new ItemData("Blue d'hide body", 5616, 125, 500, true));
        ITEM_DATABASE.put("Combat bracelet", new ItemData("Combat bracelet", 12624, 10000, 500, true));
        ITEM_DATABASE.put("Dragon battleaxe", new ItemData("Dragon battleaxe", 120000, 70, 500, true));
        ITEM_DATABASE.put("Dragon longsword", new ItemData("Dragon longsword", 60000, 70, 500, true));
        ITEM_DATABASE.put("Dragon platelegs", new ItemData("Dragon platelegs", 162000, 70, 500, true));
        ITEM_DATABASE.put("Dragon plateskirt", new ItemData("Dragon plateskirt", 162000, 70, 800, true));
        ITEM_DATABASE.put("Dragon scimitar", new ItemData("Dragon scimitar", 60000, 70, 800, true));
        ITEM_DATABASE.put("Dragon spear", new ItemData("Dragon spear", 37440, 70, 800, true));
        ITEM_DATABASE.put("Flamtaer hammer", new ItemData("Flamtaer hammer", 6000, 40, 500, true));
        ITEM_DATABASE.put("Granite longsword", new ItemData("Granite longsword", 19200, 70, 500, true));
        ITEM_DATABASE.put("Initiate sallet", new ItemData("Initiate sallet", 3600, 125, 500, true));
        ITEM_DATABASE.put("Mithril spear", new ItemData("Mithril spear", 507, 125, 500, true));
        ITEM_DATABASE.put("Mystic air staff", new ItemData("Mystic air staff", 25500, 18000, 500, true));
        ITEM_DATABASE.put("Mystic earth staff", new ItemData("Mystic earth staff", 25500, 18000, 500, true));
        ITEM_DATABASE.put("Mystic fire staff", new ItemData("Mystic fire staff", 25500, 18000, 500, true));
        ITEM_DATABASE.put("Mystic robe bottom", new ItemData("Mystic robe bottom", 48000, 125, 500, true));
        ITEM_DATABASE.put("Mystic robe bottom (dark)", new ItemData("Mystic robe bottom (dark)", 48000, 70, 800, true));
        ITEM_DATABASE.put("Mystic water staff", new ItemData("Mystic water staff", 25500, 18000, 500, true));
        ITEM_DATABASE.put("Proselyte hauberk", new ItemData("Proselyte hauberk", 7200, 70, 500, true));
        ITEM_DATABASE.put("Red d'hide body", new ItemData("Red d'hide body", 6738, 70, 700, true));
        ITEM_DATABASE.put("Runite crossbow (u)", new ItemData("Runite crossbow (u)", 9700, 10000, 500, true));
        ITEM_DATABASE.put("Rune dagger(p+)", new ItemData("Rune dagger(p+)", 4800, 70, 500, true));
        ITEM_DATABASE.put("Rune halberd", new ItemData("Rune halberd", 38400, 70, 500, true));
        ITEM_DATABASE.put("Rune hasta", new ItemData("Rune hasta", 12480, 70, 500, true));
        ITEM_DATABASE.put("Rune spear", new ItemData("Rune spear", 12480, 70, 500, true));
        ITEM_DATABASE.put("Shield left half", new ItemData("Shield left half", 66000, 50, 500, true));
        ITEM_DATABASE.put("Snakeskin shield", new ItemData("Snakeskin shield", 552, 125, 500, true));
        ITEM_DATABASE.put("Splitbark body", new ItemData("Splitbark body", 27000, 70, 500, true));
        ITEM_DATABASE.put("Water battlestaff", new ItemData("Water battlestaff", 9300, 18000, 500, true));
        
        // Additional missing items from the list
        ITEM_DATABASE.put("Leaf-bladed battleaxe", new ItemData("Leaf-bladed battleaxe", 57600, 70, 900, true));
        ITEM_DATABASE.put("Mystic robe top (dark)", new ItemData("Mystic robe top (dark)", 72000, 70, 1200, true));
        ITEM_DATABASE.put("Earth battlestaff", new ItemData("Earth battlestaff", 9300, 18000, 500, true));
        ITEM_DATABASE.put("Fire battlestaff", new ItemData("Fire battlestaff", 9300, 18000, 500, true));
        ITEM_DATABASE.put("Yew longbow", new ItemData("Yew longbow", 768, 18000, 500, true));
        ITEM_DATABASE.put("Magic longbow", new ItemData("Magic longbow", 1536, 18000, 500, true));
        
        // Additional missing items from the list - Alphabetically ordered
        ITEM_DATABASE.put("Air battlestaff", new ItemData("Air battlestaff", 9300, 18000, 500, true));
        ITEM_DATABASE.put("Blue d'hide chaps", new ItemData("Blue d'hide chaps", 2592, 125, 500, true));
        ITEM_DATABASE.put("Blue d'hide vambraces", new ItemData("Blue d'hide vambraces", 1800, 125, 500, true));
        ITEM_DATABASE.put("Dragon dagger", new ItemData("Dragon dagger", 18000, 70, 500, true));
        ITEM_DATABASE.put("Dragon halberd", new ItemData("Dragon halberd", 150000, 70, 500, true));
        ITEM_DATABASE.put("Dragon mace", new ItemData("Dragon mace", 30000, 70, 500, true));
        ITEM_DATABASE.put("Earth battlestaff", new ItemData("Earth battlestaff", 9300, 18000, 500, true));
        ITEM_DATABASE.put("Fire battlestaff", new ItemData("Fire battlestaff", 9300, 18000, 500, true));
        ITEM_DATABASE.put("Leaf-bladed battleaxe", new ItemData("Leaf-bladed battleaxe", 57600, 70, 500, true));
        ITEM_DATABASE.put("Magic longbow", new ItemData("Magic longbow", 1536, 18000, 500, true));
        ITEM_DATABASE.put("Mystic gloves (dark)", new ItemData("Mystic gloves (dark)", 6000, 70, 500, true));
        ITEM_DATABASE.put("Mystic robe top", new ItemData("Mystic robe top", 72000, 125, 500, true));
        ITEM_DATABASE.put("Mystic robe top (dark)", new ItemData("Mystic robe top (dark)", 72000, 70, 800, true));
        ITEM_DATABASE.put("Onyx bolts (e)", new ItemData("Onyx bolts (e)", 9000, 11000, 500, true));
        ITEM_DATABASE.put("Red d'hide chaps", new ItemData("Red d'hide chaps", 3108, 70, 500, true));
        ITEM_DATABASE.put("Red d'hide vambraces", new ItemData("Red d'hide vambraces", 2160, 70, 500, true));
        ITEM_DATABASE.put("Yew longbow", new ItemData("Yew longbow", 768, 18000, 500, true));
    }
    
    // State system for G.E. Dynamic Alch mode
    private enum ScriptState {
        SETUP,           // Initial setup, showing dialog
        CHECK_EXISTING_ORDERS, // Check and cancel existing G.E. orders
        ALCHING,         // Ready to start alching
        GE_BUYING,       // Buying items from Grand Exchange
        NATURE_RUNE_RESTOCK, // Restocking nature runes
        BUY_LIMIT_EXHAUSTED, // All items hit buy limits, alching remaining items
        FINAL_ORDERS,    // Placing final orders after all items alched
        JUST_ALCH,       // Just alch remaining items and logout when done
        STATUS_CHECK     // Monitor for buy limit refresh every minute
    }
    private ScriptState currentState = ScriptState.SETUP;
    
    // Profit-based item selection system
    private int currentProfitTarget = 500; // Start with 500gp profit target
    private int minProfitTarget = 400; // Minimum profit target before stopping
    private int profitDecrement = 100; // Reduce profit target by 100gp each cycle
    private List<String> itemsToTry = new ArrayList<>(); // Items to try at current profit target
    private int currentItemIndex = 0; // Current item index in the list
    private int itemsTriedThisRound = 0; // Track how many items we've tried in current round
    private long lastOrderTime = 0; // Track when we last placed orders
    private long lastGECheckTime = 0; // Track when we last checked G.E. for items
    private static final long ORDER_WAIT_TIME = 10 * 1000; // 10 seconds wait after orders
    private static final long GECheck_INTERVAL = 2 * 60 * 1000; // 2 minutes between G.E. checks (changed from 3 minutes)
    
    // Profit band tracking: start from highest maxProfit among eligible items and step down
    private List<Integer> profitBands = new ArrayList<>();
    private int currentProfitBandIndex = 0;
    
    // Auto-login tracking for when buy limits refresh
    private boolean waitingForBuyLimitRefresh = false;
    private static final int MIN_ITEMS_FOR_LOGIN = 5; // Log in when we have 5+ items available
    
    // Smart logout timer based on buy limit refresh times
    private long calculatedLogoutTime = 0; // When we should log back in
    private boolean logoutTimerSet = false; // Whether we've set the timer
    
    // Safety mechanism to prevent infinite loops
    private int finalOrdersAttempts = 0;
    private static final int MAX_FINAL_ORDERS_ATTEMPTS = 3;
    
    // Cache for total available items to prevent excessive calculations in onPaint
    private int cachedTotalAvailableItems = -1;
    private long lastTotalAvailableItemsCalculation = 0;
    private static final long TOTAL_AVAILABLE_ITEMS_CACHE_DURATION = 5000; // 5 seconds

    
    /**
     * Represents a single purchase transaction
     */
    private static class PurchaseTransaction {
        public String itemName;
        public long timestamp;
        public int quantity;
        public int pricePerItem;
        
        public PurchaseTransaction(String itemName, int quantity, int pricePerItem) {
            this.itemName = itemName;
            this.timestamp = System.currentTimeMillis();
            this.quantity = quantity;
            this.pricePerItem = pricePerItem;
        }
        
        // Default constructor for JSON deserialization
        public PurchaseTransaction() {}
    }
    
    /**
     * Represents a pending G.E. offer that hasn't completed yet
     */
    private static class PendingOffer {
        public String itemName;
        public int quantity;
        public int pricePerItem;
        public long timestamp;
        public int slot;
        
        public PendingOffer(String itemName, int quantity, int pricePerItem, int slot) {
            this.itemName = itemName;
            this.quantity = quantity;
            this.pricePerItem = pricePerItem;
            this.timestamp = System.currentTimeMillis();
            this.slot = slot;
        }
    }
    
    /**
     * Represents purchase history for an item over the last 4 hours
     */
    private static class PurchaseHistory {
        public String itemName;
        public List<PurchaseTransaction> transactions = new ArrayList<>();
        
        public PurchaseHistory(String itemName) {
            this.itemName = itemName;
        }
        
        // Default constructor for JSON deserialization
        public PurchaseHistory() {}
        
        /**
         * Adds a new purchase transaction
         */
        public void addPurchase(int quantity, int pricePerItem) {
            transactions.add(new PurchaseTransaction(itemName, quantity, pricePerItem));
            cleanupOldTransactions();
        }
        
        /**
         * Gets total quantity purchased in the last 4 hours
         */
        public int getTotalPurchased() {
            cleanupOldTransactions();
            return transactions.stream().mapToInt(t -> t.quantity).sum();
        }
        
        /**
         * Gets average price paid in the last 4 hours
         */
        public int getAveragePrice() {
            cleanupOldTransactions();
            if (transactions.isEmpty()) return 0;
            
            int totalValue = transactions.stream().mapToInt(t -> t.quantity * t.pricePerItem).sum();
            int totalQuantity = getTotalPurchased();
            return totalQuantity > 0 ? totalValue / totalQuantity : 0;
        }
        
        /**
         * Removes transactions older than 4 hours
         */
        private void cleanupOldTransactions() {
            long cutoffTime = System.currentTimeMillis() - FOUR_HOURS_MS;
            transactions.removeIf(t -> t.timestamp < cutoffTime);
        }
        
        /**
         * Checks if we can buy more (respecting 4-hour buy limits)
         */
        public boolean canBuyMore(int buyLimit) {
            return getTotalPurchased() < buyLimit;
        }
        
        /**
         * Gets remaining quantity we can buy
         */
        public int getRemainingBuyLimit(int buyLimit) {
            return Math.max(0, buyLimit - getTotalPurchased());
        }
    }

    // Removed: API-related fields - using manual prices only

    private boolean justAlchMode = false; // True if Just Alch mode is active


    
    // Cached profit calculation to prevent excessive recalculations in paint method
    private int cachedTotalProfit = 0;
    private long lastProfitCalculation = 0;
    private static final long PROFIT_CACHE_DURATION = 5000; // 5 seconds

    // Simple slot 12 tracking for cast counting and profit calculation
    private String currentSlot12Item = null; // Name of item currently in slot 12
    private int currentSlot12Quantity = 0; // Quantity of item in slot 12
    private int totalCasts = 0; // Total casts performed
    private int totalProfit = 0; // Total profit earned
    private long lastSlot12Check = 0; // Track when we last checked slot 12

    @Override
    public void onStart() {
        Logger.info("GEDynamicAlcher started!");
        startMagicLevel = Skills.getRealLevel(Skill.MAGIC);
        startMagicXP = Skills.getExperience(Skill.MAGIC);
        startTime = System.currentTimeMillis();
        
        // Initialize timers to current time to prevent immediate checks
        lastGECheckTime = System.currentTimeMillis();
        lastPurchaseHistorySave = System.currentTimeMillis();
        lastPendingOfferCleanup = System.currentTimeMillis();
        lastFileCleanup = System.currentTimeMillis();
        
        // Initialize nature rune tracking
        int startNatureRunes = Inventory.count("Nature rune");
        Logger.info("Starting with " + startNatureRunes + " nature runes");
        
        // Initialize slot 12 tracking system
        initializeSlot12Tracking();
        
        // Update nature rune price from DreamBot's LivePrices
        updateNatureRunePrice();
        
        // Clean up old transactions from file on startup
        Logger.info("Cleaning up old transactions from file on startup...");
        cleanupOldTransactionsFromFile();
        
        showCombinedWarningAndPriceDialog();
        // Note: G.E. Dynamic Alch initialization will be called after user makes choice
    }

    private void showCombinedWarningAndPriceDialog() {
        Logger.info("Preparing to show combined warning and price input dialog.");
        SwingUtilities.invokeLater(() -> {
            Logger.info("Swing thread: Building dialog components.");
            java.util.List<Item> items = Inventory.all(item -> item != null && !item.getName().equalsIgnoreCase("Coins") && !item.getName().equalsIgnoreCase("Nature rune"))
                .stream().collect(Collectors.toList());
            Logger.info("Found " + items.size() + " alchable items for price input dialog.");
            JFrame frame = new JFrame("GEDynamicAlcher - Setup");
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.setSize(420, 450);
            frame.setResizable(false);
            frame.setAlwaysOnTop(true);

            JPanel mainPanel = new JPanel();
            mainPanel.setLayout(new BoxLayout(mainPanel, BoxLayout.Y_AXIS));
            mainPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            JLabel warningLabel = new JLabel("WARNING: This script will alch EVERYTHING in your inventory (except coins/nature runes), starting with the lowest stack items.");
            warningLabel.setForeground(Color.RED);
            warningLabel.setFont(new Font("Arial", Font.BOLD, 12));
            warningLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
            warningLabel.setMaximumSize(new Dimension(380, 32));
            warningLabel.setPreferredSize(new Dimension(380, 32));
            warningLabel.setHorizontalAlignment(SwingConstants.CENTER);
            mainPanel.add(warningLabel);
            mainPanel.add(Box.createVerticalStrut(8));

            // Minimum profit threshold setting
            JPanel thresholdPanel = new JPanel();
            thresholdPanel.setLayout(new BoxLayout(thresholdPanel, BoxLayout.X_AXIS));
            thresholdPanel.setAlignmentX(Component.CENTER_ALIGNMENT);
            thresholdPanel.setMaximumSize(new Dimension(380, 30));
            
            JLabel thresholdLabel = new JLabel("Minimum Profit Threshold (gp):");
            thresholdLabel.setFont(new Font("Arial", Font.BOLD, 12));
            thresholdLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
            
            JTextField thresholdField = new JTextField("400", 6);
            thresholdField.setFont(new Font("Arial", Font.PLAIN, 12));
            thresholdField.setMaximumSize(new Dimension(80, 25));
            thresholdField.setHorizontalAlignment(SwingConstants.CENTER);
            
            thresholdPanel.add(thresholdLabel);
            thresholdPanel.add(Box.createHorizontalStrut(10));
            thresholdPanel.add(thresholdField);
            
            mainPanel.add(thresholdPanel);
            mainPanel.add(Box.createVerticalStrut(8));

            // Scrollable panel for items
            JPanel itemsPanel = new JPanel();
            itemsPanel.setLayout(new BoxLayout(itemsPanel, BoxLayout.Y_AXIS));
            java.util.List<JTextField> priceFields = new java.util.ArrayList<>();
            java.util.List<JCheckBox> skipChecks = new java.util.ArrayList<>();
            java.util.List<String> itemNames = new java.util.ArrayList<>();
            for (Item item : items) {
                String name = item.getName();
                if (itemNames.contains(name)) continue;
                itemNames.add(name);
                JPanel row = new JPanel();
                row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
                row.setMaximumSize(new Dimension(360, 22));
                JLabel label = new JLabel(name);
                label.setFont(new Font("Arial", Font.PLAIN, 11));
                label.setPreferredSize(new Dimension(110, 18));
                JTextField priceField = new JTextField(6);
                priceField.setFont(new Font("Arial", Font.PLAIN, 11));
                priceField.setMaximumSize(new Dimension(60, 18));
                JCheckBox skipBox = new JCheckBox("Skip");
                skipBox.setFont(new Font("Arial", Font.PLAIN, 11));
                row.add(label);
                row.add(Box.createHorizontalStrut(6));
                row.add(new JLabel("Buy price:"));
                row.add(priceField);
                row.add(Box.createHorizontalStrut(6));
                row.add(skipBox);
                itemsPanel.add(row);
                priceFields.add(priceField);
                skipChecks.add(skipBox);
            }
            JScrollPane scrollPane = new JScrollPane(itemsPanel);
            scrollPane.setPreferredSize(new Dimension(390, 220));
            scrollPane.setMaximumSize(new Dimension(390, 220));
            mainPanel.add(scrollPane);
            mainPanel.add(Box.createVerticalStrut(10));

            // Button panel
            JPanel buttonPanel = new JPanel();
            buttonPanel.setLayout(new BoxLayout(buttonPanel, BoxLayout.X_AXIS));
            buttonPanel.setAlignmentX(Component.CENTER_ALIGNMENT);
            
            JButton justAlchButton = new JButton("Just Alch");
            justAlchButton.setFont(new Font("Arial", Font.BOLD, 13));
            justAlchButton.addActionListener(e -> {
                Logger.info("User clicked Just Alch. Starting without price tracking.");
                
                // Read minimum profit threshold
                String thresholdText = thresholdField.getText().trim();
                try {
                    int threshold = Integer.parseInt(thresholdText);
                    minProfitTarget = threshold;
                    Logger.info("Set minimum profit threshold to: " + threshold + "gp");
                } catch (NumberFormatException ex) {
                    minProfitTarget = 400; // Default fallback
                    Logger.info("Invalid threshold input: '" + thresholdText + "', using default: " + minProfitTarget + "gp");
                }
                
                // Save current input values for profit calculation
                for (int i = 0; i < itemNames.size(); i++) {
                    String name = itemNames.get(i);
                    String priceText = priceFields.get(i).getText().trim();
                    boolean skip = skipChecks.get(i).isSelected();
                    itemSkip.put(name, skip);
                    if (!priceText.isEmpty()) {
                        try {
                            int price = Integer.parseInt(priceText);
                            itemPurchasePrices.put(name, price);
                            Logger.info("Item: " + name + ", manual price: " + price);
                        } catch (NumberFormatException ex) {
                            itemPurchasePrices.put(name, 0);
                            Logger.info("Item: " + name + ", invalid price input: '" + priceText + "'");
                        }
                    } else {
                        itemPurchasePrices.put(name, 0);
                        Logger.info("Item: " + name + ", no price entered - will use 0 for profit.");
                    }
                }
                itemAlchCount.clear(); // Reset alch count for new session
                started = true;
                justAlchMode = true; // Enable Just Alch mode
                currentState = ScriptState.JUST_ALCH; // Go directly to just alch state
                frame.dispose();
                Logger.info("Just Alch mode started - using UI prices for profit calculation.");
            });
            
            JButton dynamicAlchButton = new JButton("G.E Dynamic Alch");
            dynamicAlchButton.setFont(new Font("Arial", Font.BOLD, 13));
            dynamicAlchButton.addActionListener(e -> {
                Logger.info("User clicked G.E Dynamic Alch. Collecting input values and starting profit-based system.");
                
                // Read minimum profit threshold
                String thresholdText = thresholdField.getText().trim();
                try {
                    int threshold = Integer.parseInt(thresholdText);
                    minProfitTarget = threshold;
                    Logger.info("Set minimum profit threshold to: " + threshold + "gp");
                } catch (NumberFormatException ex) {
                    minProfitTarget = 400; // Default fallback
                    Logger.info("Invalid threshold input: '" + thresholdText + "', using default: " + minProfitTarget + "gp");
                }
                
                // Save current input values
                for (int i = 0; i < itemNames.size(); i++) {
                    String name = itemNames.get(i);
                    String priceText = priceFields.get(i).getText().trim();
                    boolean skip = skipChecks.get(i).isSelected();
                    itemSkip.put(name, skip);
                    if (!priceText.isEmpty()) {
                        try {
                            int price = Integer.parseInt(priceText);
                            itemPurchasePrices.put(name, price);
                            Logger.info("Item: " + name + ", manual price: " + price);
                        } catch (NumberFormatException ex) {
                            itemPurchasePrices.put(name, 0);
                            Logger.info("Item: " + name + ", invalid price input: '" + priceText + "'");
                        }
                    } else {
                        itemPurchasePrices.put(name, 0);
                        Logger.info("Item: " + name + ", no price entered - will use 0 for profit calculation.");
                    }
                }
                started = true;
                currentState = ScriptState.CHECK_EXISTING_ORDERS; // Go directly to checking orders
                frame.dispose();
                Logger.info("G.E Dynamic Alch mode started - entering profit-based system.");
                
                // Initialize G.E. Dynamic Alch system after user choice
                loadPurchaseHistory();
                
                // Uncomment the line below to test file save/load operations
                // testFileSaveLoad();
                
                printProfitableItems();
                updatePurchaseEligibility();
                initializeProfitBasedSystem();
                
                // Check if we should immediately transition to STATUS_CHECK (no items available)
                if (shouldImmediatelyTransitionToStatusCheck()) {
                    Logger.info("No items available on startup - transitioning to STATUS_CHECK");
                    currentState = ScriptState.STATUS_CHECK;
                }
            });
            
            buttonPanel.add(justAlchButton);
            buttonPanel.add(Box.createHorizontalStrut(10));
            buttonPanel.add(dynamicAlchButton);
            mainPanel.add(buttonPanel);
            frame.add(mainPanel);
            frame.setLocationRelativeTo(null);
            Logger.info("Showing setup dialog to user.");
            frame.setVisible(true);
        });
    }
    
    // Removed: checkGEHistoryForPrices method - no longer using G.E. history
    
    // Removed: All G.E. history related methods - no longer using G.E. history

    @Override
    public int onLoop() {
        if (!started) {
            return 1000;
        }

        // Periodic tasks
        if (shouldSavePurchaseHistory()) {
            // Logger.info("Saving purchase history to file...");
            savePurchaseHistory();
        }

        if (shouldCleanupPendingOffers()) {
            // Logger.info("Cleaning up old pending offers...");
            cleanupOldPendingOffers();
        }

        if (shouldCleanupFile()) {
            Logger.info("Cleaning up old transactions from file...");
            cleanupOldTransactionsFromFile();
            lastFileCleanup = System.currentTimeMillis();
        }

        // Always update slot 12 tracking to detect casts
        updateSlot12Tracking();
        
        if (shouldCheckGEForItems()) {
            // Logger.info("Periodic slot 12 tracking refresh...");
            updateSlot12Tracking();
        }

        // Check if we should transition to STATUS_CHECK (only when genuinely exhausted)
        if (shouldTransitionToStatusCheck()) {
            Logger.info("Genuinely exhausted all buy limits - transitioning to STATUS_CHECK");
            // Force save purchase history before transitioning
            Logger.info("Force saving purchase history before transitioning to STATUS_CHECK...");
            savePurchaseHistory();
            currentState = ScriptState.STATUS_CHECK;
            return 1000;
        }
        
        // Check if we're stuck in STATUS_CHECK state after being logged back in
        if (currentState == ScriptState.STATUS_CHECK && org.dreambot.api.Client.isLoggedIn()) {
            // Check if we have any alchable items or items available to buy
            List<Item> alchableItems = getAlchableItems();
            int totalAvailableItems = getTotalAvailableItems();
            
            if (!alchableItems.isEmpty() || totalAvailableItems >= MIN_ITEMS_FOR_LOGIN) {
                Logger.info("Detected we're stuck in STATUS_CHECK with items available - restarting script");
                Logger.info("Alchable items: " + alchableItems.size() + ", Available items to buy: " + totalAvailableItems);
                handleBuyLimitRefresh();
                return 1000;
            }
        }
        
        // State machine
        switch (currentState) {
            case SETUP:
                return handleSetupState();
            case CHECK_EXISTING_ORDERS:
                return handleCheckExistingOrdersState();
            case ALCHING:
                return handleAlchingState();
            case GE_BUYING:
                return handleGEBuyingState();
            case NATURE_RUNE_RESTOCK:
                return handleNatureRuneRestockState();
            case BUY_LIMIT_EXHAUSTED:
                // Handle buy limit exhaustion
                return handleBuyLimitExhaustedState();
            case FINAL_ORDERS:
                // Place final orders after all items are alched
                return handleFinalOrdersPlacement();
            case JUST_ALCH:
                // Just alch remaining items and logout when done
                return handleJustAlchState();
            case STATUS_CHECK:
                // Monitor for buy limit refresh every minute
                return handleStatusCheckState();
        }
        return 500;
    }
    
    /**
     * Handles the alching state
     */
    private int handleAlchingState() {
        // Close Grand Exchange if it's open (we need to alch, not buy)
        if (GrandExchange.isOpen()) {
            GrandExchange.close();
            Sleep.sleep(500, 1000);
            return 1000;
        }

        // Check if we need to buy items or if we should stop
        if (shouldStopScript()) {
            Logger.info("Stopping script - all items exhausted or minimum profit reached.");
            return stopScript();
        }
        
        // Check if we should transition to buy limit exhausted (only if no items to alch)
        if (shouldTransitionToBuyLimitExhausted()) {
            Logger.info("No more items to try at current profit target and no items to alch - transitioning to BUY_LIMIT_EXHAUSTED");
            currentState = ScriptState.BUY_LIMIT_EXHAUSTED;
            return 100;
        }

        // Check if we have any alchable items
        List<Item> alchableItems = getAlchableItems();

        if (alchableItems.isEmpty()) {
            if (justAlchMode) {
                Logger.info("No alchable items found in inventory. Just Alch mode: transitioning to JUST_ALCH state.");
                currentState = ScriptState.JUST_ALCH;
                return 100;
            } else {
                // No items to alch - immediately transition to G.E. buying if we have items to try
                if (!itemsToTry.isEmpty() && currentItemIndex < itemsToTry.size()) {
                    Logger.info("No alchable items found in inventory. Have items to try - transitioning to CHECK_EXISTING_ORDERS state.");
                    currentState = ScriptState.CHECK_EXISTING_ORDERS;
                    return 100;
                } else {
                    Logger.info("No alchable items found in inventory. No more items to try - will check if genuinely exhausted in onLoop.");
                    return 1000;
                }
            }
        }

        // Perform alching
        if (alchInventory()) {
            return 1200 + random.nextInt(400);
        }

        return 1000;
    }
    
    /**
     * Handles checking and canceling existing G.E. orders
     */
    private int handleCheckExistingOrdersState() {
        // Open Grand Exchange if not already open
        if (!GrandExchange.isOpen()) {
            GrandExchange.open();
            Sleep.sleep(1000, 2000);
            return 1000;
        }

        // Check if there are any orders to cancel
        GrandExchangeItem[] items = GrandExchange.getItems();
        boolean hasOrders = false;
        
        for (GrandExchangeItem item : items) {
            if (item != null && item.getName() != null && !item.getName().isEmpty() && !item.getName().equals("null")) {
                hasOrders = true;
                break;
            }
        }

        // If no orders exist, transition directly to buying state
        if (!hasOrders) {
            Logger.info("No existing orders found. Transitioning to buying state to place new orders.");
            currentState = ScriptState.GE_BUYING;
            return 1000;
        }

        // Cancel all existing purchase orders
        if (cancelAllPurchaseOrders()) {
            Logger.info("All existing orders cancelled. Transitioning to buying state to place new orders.");
            currentState = ScriptState.GE_BUYING;
            return 1000;
        }

        return 1000;
    }
    
    /**
     * Handles nature rune restocking
     */
    private int handleNatureRuneRestockState() {
        Logger.info("Handling nature rune restock state...");

        // First, try to collect any completed nature rune orders
        if (collectCompletedItems()) {
            Logger.info("Collecting completed nature rune orders...");
            Sleep.sleep(500, 1000);
        }

        // Check if we now have enough nature runes
        int currentNatureRunes = Inventory.count("Nature rune");
        if (currentNatureRunes >= 100) {
            Logger.info("Nature runes available (" + currentNatureRunes + "), returning to alching state");
            currentState = ScriptState.ALCHING;
            return 1000;
        }

        // Check cooldown for restock attempts
        long timeSinceLastRestockAttempt = System.currentTimeMillis() - lastNatureRuneRestockAttempt;
        if (timeSinceLastRestockAttempt < NATURE_RUNE_RESTOCK_COOLDOWN) {
            Logger.info("Nature rune restock cooldown active (" + ((NATURE_RUNE_RESTOCK_COOLDOWN - timeSinceLastRestockAttempt)/1000) + "s remaining)");
            return 2000;
        }

        // Open Grand Exchange if not already open
        if (!GrandExchange.isOpen()) {
            GrandExchange.open();
            Sleep.sleep(1000, 2000);
            return 1000;
        }

        // Attempt to restock nature runes
        if (restockNatureRunes()) {
            Logger.info("Attempting to restock nature runes...");
            lastNatureRuneRestockAttempt = System.currentTimeMillis();
            Logger.info("Successfully placed nature rune order, waiting for collection...");
            return 2000;
        }

        return 2000;
    }
    
    /**
     * Handles G.E. buying state
     */
    private int handleGEBuyingState() {
        // Open Grand Exchange if not already open
        if (!GrandExchange.isOpen()) {
            GrandExchange.open();
            Sleep.sleep(1000, 2000);
            return 1000;
        }

        // Sync pending offers with actual G.E. state to prevent tracking mismatches
        syncPendingOffersWithGE();

        // First, try to collect any completed items
        if (collectCompletedItems()) {
            Logger.info("Collected completed items from G.E.");
            Sleep.sleep(500, 1000);
        }

        // Always ensure we have maximum orders (8 for members, 3 for F2P) unless we've exhausted our items list
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        int maxSlots = isMembersWorld ? 8 : 3;
        if (getActualActiveOffers() < maxSlots) {
            if (placeOrdersToReachThree()) {
                // Check if we have any alchable items in inventory after placing orders
                List<Item> itemsAfterOrders = getAlchableItems();

                // If we have items in inventory, go to alching immediately
                if (!itemsAfterOrders.isEmpty()) {
                    Logger.info("Have " + itemsAfterOrders.size() + " alchable items after placing orders, transitioning to alching state.");
                    currentState = ScriptState.ALCHING;
                    return 1000;
                }
                
                return 2000;
            }
            
            return 2000;
        }

        // We have maximum active offers, wait for them to complete (30 seconds)
        long timeSinceLastOrder = System.currentTimeMillis() - lastOrderTime;
        if (timeSinceLastOrder > ORDER_WAIT_TIME) {
            Logger.info("No items to alch after " + (ORDER_WAIT_TIME/1000) + " seconds, cancelling orders and trying next items.");
            cancelAllPurchaseOrders();
            lastOrderTime = System.currentTimeMillis();
            // Reset to place new orders immediately
            return 1000;
        }
        
        Logger.info("Waiting for items to buy... (" + ((ORDER_WAIT_TIME - timeSinceLastOrder)/1000) + "s remaining)");
        return 2000;
    }
    
    /**
     * Collects completed items from the Grand Exchange
     */
    private boolean collectCompletedItems() {
        if (!GrandExchange.isOpen()) {
            return false;
        }

        // Record inventory before collection
        recordInventoryBeforeCollection();

        // Collect all completed offers - keep clicking until button disappears
        boolean collectedAny = false;
        int maxAttempts = 10; // Prevent infinite loop
        int attempts = 0;
        
        while (GrandExchange.isReadyToCollect() && attempts < maxAttempts) {
            Logger.info("Collecting completed items (attempt " + (attempts + 1) + "/" + maxAttempts + ")");
            GrandExchange.collect();
            Sleep.sleep(1000, 1500); // Wait for collection to complete
            collectedAny = true;
            attempts++;
        }
        
        if (attempts >= maxAttempts) {
            Logger.warn("Reached maximum collection attempts (" + maxAttempts + "), stopping collection");
        }
        
        if (collectedAny) {
            // Check for completed offers based on inventory changes
            checkForCompletedOffers();
            return true;
        }

        return false;
    }
    
    /**
     * Records inventory state before collecting items
     */
    private void recordInventoryBeforeCollection() {
        inventoryBeforeCollection.clear();
        for (Item item : Inventory.all()) {
            if (item != null && item.getName() != null) {
                String itemName = item.getName();
                int quantity = item.getAmount();
                inventoryBeforeCollection.put(itemName, quantity);
                // Logger.info("Pre-collection inventory: " + itemName + " = " + quantity);
            }
        }
    }
    
    /**
     * Checks for completed offers based on inventory changes
     */
    private void checkForCompletedOffers() {
        // Logger.info("Checking for completed offers based on inventory changes");
        
        Map<String, Integer> inventoryAfterCollection = new HashMap<>();
        for (Item item : Inventory.all()) {
            if (item != null && item.getName() != null) {
                String itemName = item.getName();
                int quantity = item.getAmount();
                inventoryAfterCollection.put(itemName, quantity);
            }
        }

        // Logger.info("Inventory before collection: " + inventoryBeforeCollection);
        // Logger.info("Inventory after collection: " + inventoryAfterCollection);
        // Logger.info("Pending offers at collection: " + pendingOffers);

        // Check for inventory changes that match pending offers
        for (Map.Entry<String, Integer> entry : inventoryAfterCollection.entrySet()) {
            String itemName = entry.getKey();
            int currentQuantity = entry.getValue();
            int previousQuantity = inventoryBeforeCollection.getOrDefault(itemName, 0);
            int quantityReceived = currentQuantity - previousQuantity;

            if (quantityReceived > 0) {
                Logger.info("Detected inventory change: " + itemName + " +" + quantityReceived + " (was " + previousQuantity + ", now " + currentQuantity + ")");

                // Skip coins and nature runes - don't record them as purchases
                if (itemName.equalsIgnoreCase("Coins") || itemName.equalsIgnoreCase("Nature rune")) {
                    Logger.info("Skipping " + itemName + " - not recording as purchase");
                    continue;
                }

                // Find matching pending offer using the item name as the key
                PendingOffer matchingOffer = pendingOffers.get(itemName);

                if (matchingOffer != null) {
                    int offerQuantity = matchingOffer.quantity;
                    int remainingQuantity = offerQuantity - quantityReceived;

                    if (remainingQuantity > 0) {
                        // Partial completion
                        Logger.info("Partial completion: " + offerQuantity + "x " + itemName + " received, " + remainingQuantity + " still pending");
                        matchingOffer.quantity = remainingQuantity;
                    } else {
                        // Full completion - get actual price from G.E.
                        int actualPrice = getActualPriceFromGE(itemName);
                        if (actualPrice > 0) {
                            Logger.info("Full completion: " + offerQuantity + "x " + itemName + " received at actual price: " + actualPrice + " gp each");
                            recordPurchase(itemName, offerQuantity, actualPrice);
                        } else {
                            // Fallback to target price if we can't get actual price
                            Logger.info("Full completion: " + offerQuantity + "x " + itemName + " received (using target price: " + matchingOffer.pricePerItem + " gp each)");
                            recordPurchase(itemName, offerQuantity, matchingOffer.pricePerItem);
                        }
                        
                        // Remove from pending offers
                        pendingOffers.remove(itemName);
                    }
                } else {
                    Logger.info("No pending offer found for: " + itemName + " (before: " + previousQuantity + ", after: " + currentQuantity + ")");
                    
                    // Fallback: Record purchase even if no pending offer found
                    // This can happen if pending offers were cleared but items were still purchased
                    if (quantityReceived > 0) {
                        Logger.info("Fallback: Recording purchase of " + quantityReceived + "x " + itemName + " (no pending offer found)");
                        // Use the target buy price as an estimate since we don't know the actual price
                        ItemData itemData = getItemData(itemName);
                        if (itemData != null) {
                            int estimatedPrice = itemData.highAlchValue - currentProfitTarget - natureRuneHighPrice;
                            recordPurchase(itemName, quantityReceived, estimatedPrice);
                        } else {
                            recordPurchase(itemName, quantityReceived, 0);
                        }
                    }
                }
            }
        }
    }
    
    /**
     * Cancels all existing purchase orders
     */
    private boolean cancelAllPurchaseOrders() {
        if (!GrandExchange.isOpen()) {
            return false;
        }

        boolean cancelledAny = false;
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3;
        boolean hasAnyOrders = false;

        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item != null && item.getName() != null && !item.getName().isEmpty() && !item.getName().equals("null")) {
                hasAnyOrders = true;
                String itemName = item.getName();
                Status status = item.getStatus();
                
                Logger.info("Cancelling offer for " + itemName + " in slot " + slot + " (status: " + status + ")");
                
                if (GrandExchange.cancelOffer(slot)) {
                    cancelledAny = true;
                    // Remove from pending offers when cancelled
                    pendingOffers.remove(itemName);
                    Sleep.sleep(500, 1000);
                }
            }
        }

        if (!hasAnyOrders) {
            Logger.info("No orders found to cancel.");
            return false;
        }

        if (cancelledAny) {
            Logger.info("Cancelled some purchase orders. Collecting any completed items.");
            collectCompletedItems();
        } else {
            Logger.info("No orders cancelled.");
        }

        return cancelledAny;
    }
    
    // Removed: fillEmptyBuySlots method - using profit-based system instead
    
    // Removed: findBestItemForSlot method - using profit-based system instead
    

    
    /**
     * Places a buy offer with profit target calculation
     */
    private boolean placeBuyOfferWithProfitTarget(String itemName) {
        ItemData itemData = getItemData(itemName);
        if (itemData == null) {
            // Logger.info("DEBUG: No item data found for " + itemName);
            return false;
        }

        // Check buy limit
        int buyLimit = itemData.buyLimit;
        int remaining = getRemainingBuyLimit(itemName, buyLimit);
        
        // Logger.info("DEBUG: Buy limit check for " + itemName + ": buy limit=" + buyLimit + ", remaining=" + remaining);
        
        if (remaining <= 0) {
            // Logger.info("DEBUG: Cannot buy " + itemName + " - buy limit reached");
            return false;
        }

        // Calculate target buy price based on profit target
        int targetBuyPrice = itemData.highAlchValue - currentProfitTarget - natureRuneHighPrice;
        
        if (targetBuyPrice <= 0) {
            // Logger.info("DEBUG: Target buy price too low for " + itemName + ": " + targetBuyPrice);
            return false;
        }

        // Find available slot
        int availableSlot = -1;
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3;
        
        // Logger.info("DEBUG: Checking " + maxSlots + " G.E. slots for " + itemName);
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item == null) {
                // Logger.info("DEBUG: Slot " + slot + " is null (available)");
                availableSlot = slot;
                break;
            } else if (item.getName() == null) {
                // Logger.info("DEBUG: Slot " + slot + " has null name (available)");
                availableSlot = slot;
                break;
            } else if (item.getName().isEmpty() || item.getName().equals("null")) {
                // Logger.info("DEBUG: Slot " + slot + " has empty/null name (available)");
                availableSlot = slot;
                break;
            } else {
                // Logger.info("DEBUG: Slot " + slot + " has item: " + item.getName() + " (not available)");
            }
        }
        
        if (availableSlot == -1) {
            // Logger.info("DEBUG: No available slot for " + itemName + " (all " + maxSlots + " slots occupied)");
            return false;
        } else {
            // Logger.info("DEBUG: Found available slot " + availableSlot + " for " + itemName);
        }

        // Calculate quantity to buy (respect buy limit and cash availability)
        int maxAffordableQuantity = calculateMaxAffordableQuantity(targetBuyPrice);
        int quantityToBuy = Math.min(remaining, maxAffordableQuantity);
        
        if (quantityToBuy <= 0) {
            if (maxAffordableQuantity <= 0) {
                // Logger.info("DEBUG: Cannot afford " + itemName + " - insufficient cash");
            } else {
                // Logger.info("DEBUG: Cannot buy " + itemName + " - buy limit reached");
            }
            return false;
        }
        
        // Logger.info("DEBUG: Placing offer for " + itemName + ": " + quantityToBuy + " @ " + targetBuyPrice + "gp each (alch value: " + itemData.highAlchValue + ", target profit: " + currentProfitTarget + "gp, nature cost: " + natureRuneHighPrice + "gp, max affordable: " + maxAffordableQuantity + ")");
        
        // Place the order using the slot
        if (GrandExchange.buyItem(itemName, quantityToBuy, targetBuyPrice)) {
            // Logger.info("DEBUG: Successfully placed buy offer for " + itemName + " (pending completion)");
            
            // Reset G.E. check timer to maximum when an order is placed
            lastGECheckTime = System.currentTimeMillis();
            // Logger.info("DEBUG: Reset G.E. check timer after placing order for " + itemName);
            
            // Add to pending offers
            PendingOffer offer = new PendingOffer(itemName, quantityToBuy, targetBuyPrice, availableSlot);
            pendingOffers.put(itemName, offer);
            
            // Add to items to try list for future attempts
            if (!itemsToTry.contains(itemName)) {
                itemsToTry.add(itemName);
                // Logger.info("DEBUG: Added " + itemName + " to items to try list for future attempts");
            }
            
            return true;
        }
        
        // Logger.info("DEBUG: Failed to place buy offer for " + itemName);
        return false;
    }
    
    /**
     * Places a buy offer for an item in the specified slot (legacy method)
     */
    private boolean placeBuyOffer(int slot, String itemName) {
        return placeBuyOfferWithProfitTarget(itemName);
    }
    
    /**
     * Places a final buy offer (ignores 4-hour purchase history)
     */
    private boolean placeFinalBuyOffer(String itemName, int buyLimit, int targetPrice) {
        // Find available slot
        int availableSlot = -1;
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3;
        
        // Logger.info("DEBUG: Checking " + maxSlots + " G.E. slots for final order: " + itemName);
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item == null) {
                // Logger.info("DEBUG: Slot " + slot + " is null (available)");
                availableSlot = slot;
                break;
            } else if (item.getName() == null) {
                // Logger.info("DEBUG: Slot " + slot + " has null name (available)");
                availableSlot = slot;
                break;
            } else if (item.getName().isEmpty() || item.getName().equals("null")) {
                // Logger.info("DEBUG: Slot " + slot + " has empty/null name (available)");
                availableSlot = slot;
                break;
            } else {
                // Logger.info("DEBUG: Slot " + slot + " has item: " + item.getName() + " (not available)");
            }
        }
        
        if (availableSlot == -1) {
            // Logger.info("DEBUG: No available slot for final order: " + itemName);
            return false;
        } else {
            // Logger.info("DEBUG: Found available slot " + availableSlot + " for final order: " + itemName);
        }
        
        // Calculate quantity to buy (respect cash availability)
        int maxAffordableQuantity = calculateMaxAffordableQuantity(targetPrice);
        int quantityToBuy = Math.min(buyLimit, maxAffordableQuantity);
        
        if (quantityToBuy <= 0) {
            if (maxAffordableQuantity <= 0) {
                // Logger.info("DEBUG: Cannot afford final order for " + itemName + " - insufficient cash");
            } else {
                // Logger.info("DEBUG: Cannot place final order for " + itemName + " - buy limit reached");
            }
            return false;
        }
        
        // Logger.info("DEBUG: Placing final offer for " + itemName + ": " + quantityToBuy + " @ " + targetPrice + "gp each (buy limit: " + buyLimit + ", max affordable: " + maxAffordableQuantity + ")");
        
        // Place the order using the slot
        if (GrandExchange.buyItem(itemName, quantityToBuy, targetPrice)) {
            // Logger.info("DEBUG: Successfully placed final buy offer for " + itemName + " (pending completion)");
            
            // Add to pending offers
            PendingOffer offer = new PendingOffer(itemName, quantityToBuy, targetPrice, availableSlot);
            pendingOffers.put(itemName, offer);
            
            return true;
        }
        
        // Logger.info("DEBUG: Failed to place final buy offer for " + itemName);
        return false;
    }

    @Override
    public void onPaint(Graphics2D g) {
        long runtime = System.currentTimeMillis() - startTime;
        double hours = runtime / 3600000.0;
        int currentLevel = Skills.getRealLevel(Skill.MAGIC);
        int currentXP = Skills.getExperience(Skill.MAGIC);
        int xpGained = currentXP - startMagicXP;
        int levelsGained = currentLevel - startMagicLevel;
        
        // Use the new slot 12 tracking system for accurate cast counting and profit calculation
        int totalCasts = this.totalCasts; // Use the tracked total casts
        int totalProfit = this.totalProfit; // Use the tracked total profit
        int profitPerHour = hours > 0 ? (int)(totalProfit / hours) : 0;
        int castsPerHour = hours > 0 ? (int)(totalCasts / hours) : 0;
        
        // Draw overlay background
        g.setColor(new Color(0, 0, 0, 180));
        g.fillRect(8, 8, 260, 170); // Increased height for new line
        g.setColor(Color.WHITE);
        g.drawRect(8, 8, 260, 170);
        g.setFont(new Font("Arial", Font.BOLD, 14));
        g.drawString("GEDynamicAlcher Stats", 16, 28);
        g.setFont(new Font("Arial", Font.PLAIN, 13));
        int y = 48;
        g.setColor(Color.CYAN);
        g.drawString("Magic Level: " + currentLevel + " (" + (levelsGained >= 0 ? "+" : "") + levelsGained + ")", 16, y); y += 18;
        g.setColor(Color.YELLOW);
        g.drawString("XP Gained: " + xpGained, 16, y); y += 18;
        g.setColor(Color.GREEN);
        g.drawString("Profit: " + totalProfit + " gp (" + profitPerHour + "/hr)", 16, y); y += 18;
        g.setColor(Color.ORANGE);
        g.drawString("Casts: " + totalCasts + " (" + castsPerHour + "/hr)", 16, y); y += 18;
        g.setColor(Color.LIGHT_GRAY);
        g.drawString("Runtime: " + formatTime(runtime), 16, y); y += 18;
        // Removed: AFK status display
        // Show profit target and items tried
        g.setColor(Color.MAGENTA);
        g.drawString("Profit Target: " + currentProfitTarget + "gp", 16, y); y += 18;
        g.drawString("Items Tried: " + itemsTriedThisRound + "/" + itemsToTry.size(), 16, y); y += 18;
        
        // Show G.E. check countdown - only when we have items to alch
        List<Item> alchableItems = Inventory.all(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        
        if (alchableItems.isEmpty() && currentState == ScriptState.ALCHING) {
            // No items and in alching state - show wait time for G.E. check
            long timeSinceLastGECheck = System.currentTimeMillis() - lastGECheckTime;
            long secondsUntilGECheck = Math.max(0, (GECheck_INTERVAL - timeSinceLastGECheck) / 1000);
            g.setColor(Color.ORANGE);
            g.drawString("G.E. Check: " + formatTime(secondsUntilGECheck * 1000), 16, y); y += 18;
        } else {
            // We have items or not in alching state - show normal countdown
            long timeSinceLastGECheck = System.currentTimeMillis() - lastGECheckTime;
            long secondsUntilGECheck = Math.max(0, (GECheck_INTERVAL - timeSinceLastGECheck) / 1000);
            g.setColor(Color.ORANGE);
            g.drawString("G.E. Check: " + formatTime(secondsUntilGECheck * 1000), 16, y); y += 18;
        }
        
        // Show current state
        g.setColor(Color.WHITE);
        g.drawString("State: " + currentState.toString(), 16, y); y += 18;
        
        // Show status check information
        if (currentState == ScriptState.STATUS_CHECK) {
            if (org.dreambot.api.Client.isLoggedIn()) {
                g.setColor(Color.ORANGE);
                g.drawString("Checking buy limits - will logout if none available", 16, y);
            } else {
                g.setColor(Color.RED);
                if (calculatedLogoutTime > 0) {
                    long timeRemaining = calculatedLogoutTime - System.currentTimeMillis();
                    if (timeRemaining > 0) {
                        g.drawString("Logged out - auto-login in " + formatTime(timeRemaining), 16, y);
                    } else {
                        g.drawString("Logged out - auto-login should happen soon", 16, y);
                    }
                } else {
                    g.drawString("Logged out - waiting for DreamBot auto-login", 16, y);
                }
            }
        }
        
        // Show total items available for purchase
        int totalAvailableItems = getTotalAvailableItems();
        g.setColor(Color.CYAN);
        g.drawString("Items Available: " + totalAvailableItems, 16, y + 18);
    }

    private String formatTime(long ms) {
        long s = ms / 1000;
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        return String.format("%02d:%02d:%02d", h, m, sec);
    }



    /**
     * Alchs items in the inventory
     */
    private boolean alchInventory() {
        // Get all alchable items (excluding coins and nature runes)
        List<Item> items = Inventory.all(item ->
            item != null &&
            !item.getName().equalsIgnoreCase("Coins") &&
            !item.getName().equalsIgnoreCase("Nature rune")
        );

        if (items.isEmpty()) {
            Logger.info("No alchable items found.");
            return false;
        }

        // Find the item with the lowest stack size (to alch efficiently)
        Item lowestStack = null;
        int minAmount = Integer.MAX_VALUE;
        
        for (Item item : items) {
            if (item.getAmount() < minAmount) {
                minAmount = item.getAmount();
                lowestStack = item;
            }
        }

        if (lowestStack == null) {
            Logger.info("No lowest stack item found.");
            return false;
        }

        // Check if we have nature runes
        if (Inventory.count("Nature rune") <= 0) {
            Logger.info("Out of nature runes! Transitioning to nature rune restock state.");
            currentState = ScriptState.NATURE_RUNE_RESTOCK;
            return false;
        }

        // Move the selected item to slot 12 for easy alching
        if (lowestStack.getSlot() != 12) {
            // Use drag and drop to move item to slot 12
            if (Inventory.drag(lowestStack, 12)) {
                Sleep.sleep(1000, 1500); // Increased wait time for item to settle
            } else {
                Logger.warn("Failed to drag item to slot 12");
                return false;
            }
        }

        // Check if we have an item in slot 12 to alch (with retry)
        Item toAlch = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            toAlch = Inventory.getItemInSlot(12);
            if (toAlch != null) {
                break;
            }
            Sleep.sleep(500, 1000);
        }

        if (toAlch == null) {
            Logger.warn("No item found in slot 12 after retries, returning false");
            return false;
        }

        // Skip if the item is coins or nature runes
        if (toAlch.getName().equalsIgnoreCase("Coins") || toAlch.getName().equalsIgnoreCase("Nature rune")) {
            Logger.warn("Item in slot 12 is coins or nature rune, skipping");
            return false;
        }

        // Cast High Alchemy
        if (Magic.castSpell(Normal.HIGH_LEVEL_ALCHEMY)) {
            Sleep.sleep(200, 400);
            
            // Click on the item in slot 12
            if (toAlch.interact("Cast")) {
                Sleep.sleep(200, 400);
                
                // Update slot 12 tracking to detect the cast
                updateSlot12Tracking();
                
                return true;
            } else {
                Logger.warn("Failed to click on item for alching");
                return false;
            }
        } else {
            Logger.warn("Failed to cast High Alchemy spell");
            return false;
        }
    }

    @Override
    public void onExit() {
        Logger.info("Saving purchase history to file...");
        savePurchaseHistory();
        
        // Clean up old transactions from file on exit
        Logger.info("Cleaning up old transactions from file on exit...");
        cleanupOldTransactionsFromFile();
        
        Logger.info("GEDynamicAlcher stopped!");
    }
    
    /**
     * Loads purchase history from JSON file
     */
    private void loadPurchaseHistory() {
        try {
            // Create directory if it doesn't exist
            String scriptsDir = getDreamBotScriptsDirectory();
            Path dirPath = Paths.get(scriptsDir, PURCHASE_HISTORY_DIR);
            if (!Files.exists(dirPath)) {
                Files.createDirectories(dirPath);
                Logger.info("Created purchase history directory: " + dirPath);
            }
            
            Path filePath = dirPath.resolve(getPurchaseHistoryFilename());
            if (Files.exists(filePath)) {
                String content = new String(Files.readAllBytes(filePath));
                String[] lines = content.split("\n");
                
                int transactionsLoaded = 0;
                for (String line : lines) {
                    if (line.trim().isEmpty()) continue;
                    
                    String[] parts = line.split(",");
                    if (parts.length == 4) {
                        try {
                            String itemName = parts[0];
                            long timestamp = Long.parseLong(parts[1]);
                            int quantity = Integer.parseInt(parts[2]);
                            int pricePerItem = Integer.parseInt(parts[3]);
                            
                            // Only load transactions from the last 4 hours
                            if (System.currentTimeMillis() - timestamp < FOUR_HOURS_MS) {
                                // Directly add to purchase history without side effects
                                PurchaseHistory history = itemPurchaseHistory.computeIfAbsent(itemName, PurchaseHistory::new);
                                PurchaseTransaction transaction = new PurchaseTransaction(itemName, quantity, pricePerItem);
                                transaction.timestamp = timestamp; // Override with file timestamp
                                history.transactions.add(transaction);
                                transactionsLoaded++;
                                Logger.info("Loaded transaction: " + quantity + "x " + itemName + " at " + pricePerItem + "gp (age: " + ((System.currentTimeMillis() - timestamp) / (60 * 60 * 1000)) + " hours)");
                            }
                        } catch (NumberFormatException e) {
                            Logger.warn("Invalid line format in purchase history: " + line);
                        }
                    }
                }
                Logger.info("Loaded " + transactionsLoaded + " transactions from purchase history file");
                Logger.info("Loaded purchase history from file: " + filePath);
            } else {
                // Create empty file if it doesn't exist
                try {
                    Files.createFile(filePath);
                    Logger.info("Created new purchase history file: " + filePath);
                } catch (Exception e) {
                    Logger.warn("Could not create purchase history file: " + e.getMessage());
                }
                Logger.info("No purchase history file found, starting fresh");
            }
        } catch (Exception e) {
            Logger.warn("Error loading purchase history: " + e.getMessage());
        }
    }
    
    /**
     * Saves purchase history to text file
     */
    private void savePurchaseHistory() {
        try {
            // Create directory if it doesn't exist
            String scriptsDir = getDreamBotScriptsDirectory();
            Path dirPath = Paths.get(scriptsDir, PURCHASE_HISTORY_DIR);
            if (!Files.exists(dirPath)) {
                Files.createDirectories(dirPath);
            }
            
            Path filePath = dirPath.resolve(getPurchaseHistoryFilename());
            StringBuilder sb = new StringBuilder();
            
            // Debug: Log the state before cleanup
            Logger.info("Before cleanup - Total items in purchase history: " + itemPurchaseHistory.size());
            int totalTransactions = 0;
            for (Map.Entry<String, PurchaseHistory> entry : itemPurchaseHistory.entrySet()) {
                totalTransactions += entry.getValue().transactions.size();
            }
            Logger.info("Before cleanup - Total transactions: " + totalTransactions);
            
            // Clean up old transactions before saving
            cleanupOldTransactionsFromMemory();
            
            // Debug: Log the state after cleanup
            Logger.info("After cleanup - Total items in purchase history: " + itemPurchaseHistory.size());
            totalTransactions = 0;
            for (Map.Entry<String, PurchaseHistory> entry : itemPurchaseHistory.entrySet()) {
                totalTransactions += entry.getValue().transactions.size();
            }
            Logger.info("After cleanup - Total transactions: " + totalTransactions);
            
            // Save all transactions in simple CSV format: itemName,timestamp,quantity,pricePerItem
            for (Map.Entry<String, PurchaseHistory> entry : itemPurchaseHistory.entrySet()) {
                String itemName = entry.getKey();
                PurchaseHistory history = entry.getValue();
                
                Logger.info("Saving " + history.transactions.size() + " transactions for " + itemName);
                
                for (PurchaseTransaction trans : history.transactions) {
                    sb.append(itemName).append(",")
                      .append(trans.timestamp).append(",")
                      .append(trans.quantity).append(",")
                      .append(trans.pricePerItem).append("\n");
                }
            }
            
            String content = sb.toString();
            Logger.info("Writing " + content.split("\n").length + " lines to file");
            
            Files.write(filePath, content.getBytes());
            lastPurchaseHistorySave = System.currentTimeMillis(); // Update timestamp
            Logger.info("Purchase history saved to file: " + filePath);
            Logger.info("Saving purchase history to: " + filePath.toAbsolutePath());
        } catch (Exception e) {
            Logger.warn("Error saving purchase history: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Cleans up old transactions from memory (older than 4 hours)
     */
    private void cleanupOldTransactionsFromMemory() {
        long cutoffTime = System.currentTimeMillis() - FOUR_HOURS_MS;
        long currentTime = System.currentTimeMillis();
        int removedCount = 0;
        
        Logger.info("Memory cleanup: Current time: " + currentTime + ", Cutoff time: " + cutoffTime + " (4 hours ago)");
        
        // Use iterator to safely remove items while iterating
        java.util.Iterator<Map.Entry<String, PurchaseHistory>> iterator = itemPurchaseHistory.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, PurchaseHistory> entry = iterator.next();
            String itemName = entry.getKey();
            PurchaseHistory history = entry.getValue();
            
            // Remove old transactions
            int beforeSize = history.transactions.size();
            history.transactions.removeIf(t -> {
                long ageInHours = (currentTime - t.timestamp) / (60 * 60 * 1000);
                boolean isOld = t.timestamp < cutoffTime;
                if (isOld) {
                    Logger.info("Memory cleanup: REMOVING transaction for " + itemName + " (age: " + ageInHours + " hours)");
                }
                return isOld;
            });
            int afterSize = history.transactions.size();
            removedCount += (beforeSize - afterSize);
            
            // If no transactions left for this item, remove the entire history entry
            if (history.transactions.isEmpty()) {
                iterator.remove(); // Safe removal using iterator
                Logger.info("Removed empty purchase history for " + itemName);
            }
        }
        
        if (removedCount > 0) {
            Logger.info("Cleaned up " + removedCount + " old transactions from memory (older than 4 hours)");
        } else {
            Logger.info("No old transactions found in memory to clean up");
        }
    }
    
    /**
     * Cleans up old transactions directly from the text file
     */
    private void cleanupOldTransactionsFromFile() {
        try {
            String scriptsDir = getDreamBotScriptsDirectory();
            Path dirPath = Paths.get(scriptsDir, PURCHASE_HISTORY_DIR);
            Path filePath = dirPath.resolve(getPurchaseHistoryFilename());
            
            if (!Files.exists(filePath)) {
                return; // No file to clean
            }
            
            String content = new String(Files.readAllBytes(filePath));
            String[] lines = content.split("\n");
            long cutoffTime = System.currentTimeMillis() - FOUR_HOURS_MS;
            long currentTime = System.currentTimeMillis();
            
            StringBuilder sb = new StringBuilder();
            int keptCount = 0;
            int removedCount = 0;
            int invalidLines = 0;
            
            for (String line : lines) {
                if (line.trim().isEmpty()) {
                    invalidLines++;
                    continue;
                }
                
                String[] parts = line.split(",");
                if (parts.length == 4) {
                    try {
                        long timestamp = Long.parseLong(parts[1]);
                        long ageInHours = (currentTime - timestamp) / (60 * 60 * 1000);
                        
                        if (timestamp >= cutoffTime) {
                            // Keep this line (within 4 hours)
                            sb.append(line).append("\n");
                            keptCount++;
                        } else {
                            // Remove this line (older than 4 hours)
                            removedCount++;
                        }
                    } catch (NumberFormatException e) {
                        Logger.warn("File cleanup: Invalid timestamp in line: " + line);
                        invalidLines++;
                    }
                } else {
                    Logger.warn("File cleanup: Invalid line format: " + line);
                    invalidLines++;
                }
            }
            
            // Write back the cleaned content
            Files.write(filePath, sb.toString().getBytes());
            
            if (removedCount > 0) {
                Logger.info("Cleaned up " + removedCount + " old transactions from file");
            }
            
        } catch (Exception e) {
            Logger.warn("Error cleaning up old transactions from file: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Records a new purchase in the history
     */
    public void recordPurchase(String itemName, int quantity, int pricePerItem) {
        Logger.info("=== RECORDING PURCHASE ===");
        Logger.info("Item: " + itemName + ", Quantity: " + quantity + ", Price: " + pricePerItem + "gp");
        
        PurchaseHistory history = itemPurchaseHistory.computeIfAbsent(itemName, PurchaseHistory::new);
        Logger.info("Purchase history for " + itemName + " - transactions before: " + history.transactions.size());
        
        history.addPurchase(quantity, pricePerItem);
        Logger.info("Purchase history for " + itemName + " - transactions after: " + history.transactions.size());
        Logger.info("Recorded purchase: " + quantity + "x " + itemName + " at " + pricePerItem + " gp each");
        
        // Invalidate cache since purchase history changed
        cachedTotalAvailableItems = -1;
        
        // Update items to try list after recording purchase (in case item reached buy limit)
        updateItemsToTryIfNeeded();
        
        Logger.info("=== END RECORDING PURCHASE ===");
    }
    
    /**
     * Test method to verify file save/load operations work correctly
     */
    private void testFileSaveLoad() {
        Logger.info("=== TESTING FILE SAVE/LOAD OPERATIONS ===");
        
        // Save current state
        Map<String, PurchaseHistory> originalHistory = new HashMap<>(itemPurchaseHistory);
        
        // Clear history and add some test data
        itemPurchaseHistory.clear();
        recordPurchase("Test Item 1", 10, 1000);
        recordPurchase("Test Item 2", 5, 2000);
        recordPurchase("Test Item 1", 15, 1100); // Second purchase of same item
        
        Logger.info("Added test data - items: " + itemPurchaseHistory.size());
        
        // Save to file
        savePurchaseHistory();
        
        // Clear memory and reload
        itemPurchaseHistory.clear();
        Logger.info("Cleared memory - items: " + itemPurchaseHistory.size());
        
        loadPurchaseHistory();
        Logger.info("Reloaded from file - items: " + itemPurchaseHistory.size());
        
        // Verify data
        for (Map.Entry<String, PurchaseHistory> entry : itemPurchaseHistory.entrySet()) {
            String itemName = entry.getKey();
            PurchaseHistory history = entry.getValue();
            Logger.info("Item: " + itemName + ", Transactions: " + history.transactions.size() + ", Total purchased: " + history.getTotalPurchased());
        }
        
        // Restore original state
        itemPurchaseHistory.clear();
        itemPurchaseHistory.putAll(originalHistory);
        
        Logger.info("=== FILE SAVE/LOAD TEST COMPLETED ===");
    }
    
    /**
     * Gets total purchased quantity for an item in the last 4 hours
     */
    public int getTotalPurchased(String itemName) {
        PurchaseHistory history = itemPurchaseHistory.get(itemName);
        return history != null ? history.getTotalPurchased() : 0;
    }
    
    /**
     * Gets average price paid for an item in the last 4 hours
     */
    public int getAveragePrice(String itemName) {
        PurchaseHistory history = itemPurchaseHistory.get(itemName);
        int averagePrice = history != null ? history.getAveragePrice() : 0;
        return averagePrice;
    }
    
    /**
     * Checks if we can buy more of an item (respecting 4-hour buy limits)
     */
    public boolean canBuyMore(String itemName, int buyLimit) {
        PurchaseHistory history = itemPurchaseHistory.get(itemName);
        return history == null || history.canBuyMore(buyLimit);
    }
    
    /**
     * Gets remaining quantity we can buy of an item
     */
    public int getRemainingBuyLimit(String itemName, int buyLimit) {
        PurchaseHistory history = itemPurchaseHistory.get(itemName);
        return history != null ? history.getRemainingBuyLimit(buyLimit) : buyLimit;
    }
    
    // Profit-based item selection system methods
    
    /**
     * Initializes the profit-based item selection system
     */
    private void initializeProfitBasedSystem() {
        buildProfitBands();
        currentItemIndex = 0;
        itemsTriedThisRound = 0; // Reset items tried counter for new session
        if (!profitBands.isEmpty()) {
            currentProfitBandIndex = 0;
            currentProfitTarget = profitBands.get(0);
        } else {
            // Fallback to existing defaults if no bands could be built
            currentProfitBandIndex = 0;
            currentProfitTarget = 500;
        }
        updateItemsToTry(false); // Reset index for new session
        Logger.info("Initialized profit-based system with highest profit band target: " + currentProfitTarget + "gp");
    }
    
    /**
     * Updates the list of items to try at the current profit target
     */
    private void updateItemsToTry() {
        updateItemsToTry(false);
    }

    /**
     * Updates the list of items to try at the current profit target
     * @param preserveIndex Whether to preserve the current item index
     */
    private void updateItemsToTry(boolean preserveIndex) {
        if (!preserveIndex) {
            currentItemIndex = 0;
        }
        
        itemsToTry.clear();
        
        // Check if we're on a members world
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        // Logger.info("=== DEBUG: Updating items to try at " + currentProfitTarget + "gp profit target ===");
        // Logger.info("World type: " + (isMembersWorld ? "Members" : "F2P"));
        // Logger.info("Nature rune price: " + natureRuneHighPrice + "gp");
        
        // Get items filtered by membership status and sorted by maxProfit
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int alchValue = itemData.highAlchValue;
                int targetBuyPrice = alchValue - currentProfitTarget - natureRuneHighPrice;
                
                // Directly check buy limit instead of relying on cached eligibility
                int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                boolean eligible = remaining > 0;
                
                // On members worlds, be more inclusive to get more items for diversity
                // On F2P worlds, be more selective due to limited slots
                boolean inCurrentBand;
                if (isMembersWorld) {
                    // Include items within 200gp of current profit target for more diversity
                    inCurrentBand = itemData.maxProfit >= (currentProfitTarget - 200);
                } else {
                    // F2P: only include items with maxProfit >= current profit band target
                    inCurrentBand = itemData.maxProfit >= currentProfitTarget;
                }
                
                // Logger.info("Checking " + itemName + " (members: " + itemData.members + "): alch=" + alchValue + ", maxProfit=" + itemData.maxProfit + ", targetBuy=" + targetBuyPrice + ", remaining=" + remaining + "/" + itemData.buyLimit + ", eligible=" + eligible + ", inBand=" + inCurrentBand);
                
                if (targetBuyPrice > 0 && eligible && inCurrentBand) {
                    itemsToTry.add(itemName);
                    // Logger.info("  -> ADDED to items to try");
                } else {
                    if (targetBuyPrice <= 0) {
                        // Logger.info("  -> REJECTED: target buy price too low");
                    } else if (!eligible) {
                        // Logger.info("  -> REJECTED: buy limit reached (remaining: " + remaining + "/" + itemData.buyLimit + ")");
                    } else if (!inCurrentBand) {
                        // Logger.info("  -> REJECTED: below current profit band");
                    }
                }
            }
        }
        
        // Logger.info("Updated items to try: " + itemsToTry.size() + " items at " + currentProfitTarget + "gp profit target");
        // Logger.info("=== END DEBUG ===");
    }
    
    /**
     * Gets the next item to try from the itemsToTry list
     */
    private String getNextItemToTry() {
        // Safety check to prevent array index out of bounds
        if (itemsToTry.isEmpty() || currentItemIndex >= itemsToTry.size()) {
            // We've tried all items at this profit target
            Logger.info("No more items to try at current profit target: " + currentProfitTarget + "gp");
            return null;
        }

        String itemName = itemsToTry.get(currentItemIndex);
        currentItemIndex++;
        return itemName;
    }
    
    /**
     * Reduces the profit target and updates the items to try
     */
    private void reduceProfitTarget() {
        // Step down to the next profit band (e.g., 1000 -> 900 -> ...), accumulating more items
        if (!profitBands.isEmpty() && currentProfitBandIndex < (profitBands.size() - 1)) {
            currentProfitBandIndex++;
            currentProfitTarget = profitBands.get(currentProfitBandIndex);
            Logger.info("Stepped down to next profit band: " + currentProfitTarget + "gp (band index " + currentProfitBandIndex + "/" + (profitBands.size() - 1) + ")");
            itemsTriedThisRound = 0; // Reset items tried counter when profit band changes
            updateItemsToTry();
            return;
        }
        // Fallback to legacy decrement if bands were not built
        if (currentProfitTarget > minProfitTarget) {
            currentProfitTarget -= profitDecrement;
            Logger.info("Reduced profit target to: " + currentProfitTarget + "gp (fallback)");
            itemsTriedThisRound = 0;
            updateItemsToTry();
        }
    }
    
    /**
     * Determines if the script should stop (only when genuinely exhausted)
     */
    private boolean shouldStopScript() {
        // Check if we've reached minimum profit target with no items available
        if (currentProfitTarget <= minProfitTarget && itemsToTry.isEmpty()) {
            Logger.info("Reached minimum profit target (" + minProfitTarget + "gp) with no items available. Stopping script.");
            return true;
        }

        return false;
    }
    
    /**
     * Determines if we should transition to STATUS_CHECK (only when genuinely exhausted)
     */
    private boolean shouldTransitionToStatusCheck() {
        // Only check if we're currently in ALCHING state and have no items to alch
        if (currentState != ScriptState.ALCHING) {
            return false;
        }
        
        // Check if we have any alchable items
        List<Item> alchableItems = getAlchableItems();
        if (!alchableItems.isEmpty()) {
            return false; // Still have items to alch
        }
        
        // Check if we're logged in
        if (!org.dreambot.api.Client.isLoggedIn()) {
            return false; // Don't transition if we're logged out (might be AFK logout)
        }
        
        // Check if we have any items available for purchase (only items that have been purchased and have remaining buy limits)
        int totalAvailableItems = getTotalAvailableItems();
        if (totalAvailableItems >= MIN_ITEMS_FOR_LOGIN) {
            return false; // Still have items available to buy
        }
        
        // Check if we've reached minimum profit target
        if (currentProfitTarget > minProfitTarget) {
            return false; // Haven't reached minimum profit target yet
        }
        
        // If we get here, we're genuinely exhausted
        Logger.info("Genuinely exhausted: no items to alch, logged in, no items available to buy, at minimum profit target");
        return true;
    }
    
    /**
     * Determines if we should transition to BUY_LIMIT_EXHAUSTED state
     * Only transitions if we have no items to alch AND no more items to try at ANY profit band
     */
    private boolean shouldTransitionToBuyLimitExhausted() {
        // Check if we have any alchable items - if so, stay in ALCHING state
        List<Item> alchableItems = getAlchableItems();
        if (!alchableItems.isEmpty()) {
            return false; // Still have items to alch, don't transition
        }
        
        // Check if we've exhausted all items at current profit target
        if (currentItemIndex >= itemsToTry.size() && itemsToTry.size() > 0) {
            // Before transitioning, check if we can step down to lower profit bands
            if (currentProfitBandIndex < profitBands.size() - 1) {
                Logger.info("Exhausted current profit band " + currentProfitTarget + "gp, stepping down to lower profit bands");
                reduceProfitTarget(); // Actually step down to the next profit band
                return false; // Don't transition yet, we now have new items to try
            }
            return true; // No more profit bands to try
        }
        
        // Check if all items in database have reached their 4-hour buy limits
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        boolean allItemsExhausted = true;
        
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                if (remaining > 0) {
                    allItemsExhausted = false;
                    break;
                }
            }
        }
        
        return allItemsExhausted; // Only transition if all items exhausted AND no items to alch
    }
    
    /**
     * Determines if we should immediately transition to STATUS_CHECK on startup
     */
    private boolean shouldImmediatelyTransitionToStatusCheck() {
        // Check if we're logged in
        if (!org.dreambot.api.Client.isLoggedIn()) {
            return false; // Don't transition if we're logged out
        }
        
        // Check if we have any alchable items
        List<Item> alchableItems = getAlchableItems();
        if (!alchableItems.isEmpty()) {
            return false; // Still have items to alch
        }
        
        // Check if we have any items available for purchase
        int totalAvailableItems = getTotalAvailableItems();
        if (totalAvailableItems >= MIN_ITEMS_FOR_LOGIN) {
            return false; // Still have items available to buy
        }
        
        // If we get here, we have no items to alch and no items available to buy
        Logger.info("No items available on startup: no items to alch, no items available to buy");
        return true;
    }
    
    /**
     * Checks if we should log in due to buy limit refresh
     */
    private boolean shouldLogInForBuyLimitRefresh() {
        // Count how many items are available for purchase (not at buy limit)
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        int availableItems = 0;
        
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                if (remaining > 0) {
                    availableItems++;
                    if (availableItems >= MIN_ITEMS_FOR_LOGIN) {
                        Logger.info("Found " + availableItems + " items available for purchase - buy limits have likely refreshed");
                        return true;
                    }
                }
            }
        }
        
        Logger.info("Only " + availableItems + " items available for purchase - waiting for more buy limits to refresh");
        return false;
    }
    
    /**
     * Stops the script and logs out
     */
    private int stopScript() {
        Logger.info("Stopping script and logging out...");
        
        // Save purchase history before stopping
        savePurchaseHistory();
        
        Logger.info("Script stopped successfully.");
        return -1; // Stop the script
    }
    
    /**
     * Gets the total number of items available for purchase based on buy limits
     * Counts items that we can still buy (never purchased OR have remaining buy limits)
     */
    private int getTotalAvailableItems() {
        // Check cache first
        long currentTime = System.currentTimeMillis();
        if (cachedTotalAvailableItems >= 0 && 
            (currentTime - lastTotalAvailableItemsCalculation) < TOTAL_AVAILABLE_ITEMS_CACHE_DURATION) {
            return cachedTotalAvailableItems;
        }
        
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        int totalAvailable = 0;
        
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                // Count items that we can still buy (never purchased OR have remaining buy limits)
                PurchaseHistory history = itemPurchaseHistory.get(itemName);
                if (history == null || history.transactions.isEmpty()) {
                    // Never purchased - can buy up to full buy limit
                    totalAvailable++;
                } else {
                    // Has been purchased - check remaining buy limit
                    int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                    if (remaining > 0) {
                        totalAvailable++;
                    }
                }
            }
        }
        
        // Update cache
        cachedTotalAvailableItems = totalAvailable;
        lastTotalAvailableItemsCalculation = currentTime;
        
        return totalAvailable;
    }
    
    /**
     * Calculates when the next buy limit refresh will occur (when 5+ items will be available)
     * Treats unpurchased items as if they were purchased at the lowest profit margin
     */
    private long calculateNextBuyLimitRefresh() {
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        long currentTime = System.currentTimeMillis();
        long earliestRefreshTime = Long.MAX_VALUE;
        int itemsThatWillRefresh = 0;
        int unpurchasedItems = 0;
        
        Logger.info("=== CALCULATING SMART LOGOUT TIMER ===");
        
        // Check each item's purchase history to find when it will refresh
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                PurchaseHistory history = itemPurchaseHistory.get(itemName);
                
                if (history != null && !history.transactions.isEmpty()) {
                    // Item has been purchased - calculate refresh time
                    long oldestTransaction = history.transactions.stream()
                        .mapToLong(t -> t.timestamp)
                        .min()
                        .orElse(0);
                    
                    if (oldestTransaction > 0) {
                        long refreshTime = oldestTransaction + FOUR_HOURS_MS;
                        
                        if (refreshTime > currentTime) {
                            Logger.info("Item " + itemName + ": purchased, refreshes in " + formatTime(refreshTime - currentTime));
                            
                            if (refreshTime < earliestRefreshTime) {
                                earliestRefreshTime = refreshTime;
                                itemsThatWillRefresh = 1; // Reset count for new earliest time
                            } else if (refreshTime == earliestRefreshTime) {
                                itemsThatWillRefresh++;
                            }
                        }
                    }
                } else {
                    // Item has NOT been purchased yet - treat as if purchased at lowest profit margin
                    unpurchasedItems++;
                    Logger.info("Item " + itemName + ": NOT purchased yet (treating as purchased at lowest profit margin)");
                    
                    // Calculate when this item would refresh if purchased now at lowest profit margin
                    long theoreticalRefreshTime = currentTime + FOUR_HOURS_MS;
                    
                    if (theoreticalRefreshTime < earliestRefreshTime) {
                        earliestRefreshTime = theoreticalRefreshTime;
                        itemsThatWillRefresh = 1; // Reset count for new earliest time
                    } else if (theoreticalRefreshTime == earliestRefreshTime) {
                        itemsThatWillRefresh++;
                    }
                }
            }
        }
        
        Logger.info("Unpurchased items: " + unpurchasedItems + ", Items that will refresh: " + itemsThatWillRefresh);
        
        // Calculate total items available at the earliest refresh time
        int totalAvailableAtEarliest = itemsThatWillRefresh;
        
        if (earliestRefreshTime != Long.MAX_VALUE && totalAvailableAtEarliest >= MIN_ITEMS_FOR_LOGIN) {
            Logger.info("Total availability at " + formatTime(earliestRefreshTime - currentTime) + ": " + 
                       totalAvailableAtEarliest + " items (including unpurchased items treated as purchased)");
            return earliestRefreshTime;
        }
        
        // If we still don't have enough, we need to wait for more items to refresh
        // Check if we can reach 5 items by waiting for more refresh times
        if (earliestRefreshTime != Long.MAX_VALUE) {
            Logger.info("Not enough items at earliest refresh time. Checking for more refresh times...");
            
            // Find all refresh times and count items available at each time
            java.util.Map<Long, Integer> refreshTimeCounts = new java.util.HashMap<>();
            
            for (String itemName : getItemsByMembership(isMembersWorld)) {
                ItemData itemData = getItemData(itemName);
                if (itemData != null) {
                    PurchaseHistory history = itemPurchaseHistory.get(itemName);
                    if (history != null && !history.transactions.isEmpty()) {
                        long oldestTransaction = history.transactions.stream()
                            .mapToLong(t -> t.timestamp)
                            .min()
                            .orElse(0);
                        
                        if (oldestTransaction > 0) {
                            long refreshTime = oldestTransaction + FOUR_HOURS_MS;
                            if (refreshTime > currentTime) {
                                refreshTimeCounts.put(refreshTime, refreshTimeCounts.getOrDefault(refreshTime, 0) + 1);
                            }
                        }
                    } else {
                        // Unpurchased item - treat as if purchased now
                        long theoreticalRefreshTime = currentTime + FOUR_HOURS_MS;
                        refreshTimeCounts.put(theoreticalRefreshTime, refreshTimeCounts.getOrDefault(theoreticalRefreshTime, 0) + 1);
                    }
                }
            }
            
            // Find the earliest time when we'll have 5+ items total
            long targetTime = Long.MAX_VALUE;
            for (java.util.Map.Entry<Long, Integer> entry : refreshTimeCounts.entrySet()) {
                long refreshTime = entry.getKey();
                int itemsRefreshing = entry.getValue();
                
                if (itemsRefreshing >= MIN_ITEMS_FOR_LOGIN && refreshTime < targetTime) {
                    targetTime = refreshTime;
                    Logger.info("Found target time: " + formatTime(targetTime - currentTime) + " with " + itemsRefreshing + " items available");
                }
            }
            
            if (targetTime != Long.MAX_VALUE) {
                return targetTime;
            }
        }
        
        // Fallback: if we can't calculate a specific time, use 4 hours from now
        Logger.info("Could not calculate specific refresh time, using 4-hour fallback");
        return currentTime + FOUR_HOURS_MS;
    }
    
    // Removed performAFKActions() method - no longer needed since we logout
    
    /**
     * Handles buy limit refresh detection and script restart
     */
    private void handleBuyLimitRefresh() {
        Logger.info("=== BUY LIMITS REFRESHED - RESTARTING SCRIPT ===");
        
        // Save current state
        savePurchaseHistory();
        
        // Clear purchase history since buy limits have refreshed
        Logger.info("Clearing purchase history since buy limits have refreshed...");
        itemPurchaseHistory.clear();
        
        // Invalidate cache since purchase history was cleared
        cachedTotalAvailableItems = -1;
        
        // Reset script state
        currentState = ScriptState.CHECK_EXISTING_ORDERS;
        currentItemIndex = 0;
        itemsTriedThisRound = 0;
        
        // Reinitialize the profit-based system
        Logger.info("Reinitializing profit-based system for fresh buy limits...");
        updatePurchaseEligibility();
        initializeProfitBasedSystem();
        
        Logger.info("Buy limit refresh completed. Ready to start buying again.");
    }
    
    /**
     * Handles the status check state - logs out with smart timer based on buy limit refresh
     */
    private int handleStatusCheckState() {
        // If we're still logged in, calculate logout timer and log out
        if (org.dreambot.api.Client.isLoggedIn()) {
            Logger.info("All items exhausted - calculating smart logout timer...");
            
            // Calculate when buy limits will refresh
            if (!logoutTimerSet) {
                calculatedLogoutTime = calculateNextBuyLimitRefresh();
                logoutTimerSet = true;
                Logger.info("Smart logout timer calculated: " + formatTime(calculatedLogoutTime - System.currentTimeMillis()) + " from now");
            }
            
            // Close any open interfaces
            if (GrandExchange.isOpen()) {
                GrandExchange.close();
                Sleep.sleep(500, 1000);
            }
            
            if (org.dreambot.api.methods.container.impl.bank.Bank.isOpen()) {
                org.dreambot.api.methods.container.impl.bank.Bank.close();
                Sleep.sleep(500, 1000);
            }
            
            // Logout and let DreamBot handle re-login after calculated time
            if (org.dreambot.api.Client.logout()) {
                long waitTime = calculatedLogoutTime - System.currentTimeMillis();
                Logger.info("Successfully logged out. DreamBot will auto-login in " + formatTime(waitTime));
                Logger.info("IMPORTANT: Set DreamBot's logout timer to " + (waitTime / 1000 / 60) + " minutes for optimal timing");
                return (int) Math.max(60000, waitTime - 30000); // Wait until 30 seconds before calculated time
            } else {
                Logger.warn("Failed to logout, will try again");
                return 5000;
            }
        }
        
        // We're logged back in - check for buy limit refresh
        Logger.info("Logged back in - checking for buy limit refresh...");
        
        // Reset logout timer flag since we're back
        logoutTimerSet = false;
        
        // Always check if we should restart the script when we log back in
        // This handles cases where DreamBot auto-logs back in earlier than expected
        Logger.info("Checking if we should restart the script after re-login...");
        
        // Count available items (only items that have been purchased and have remaining buy limit)
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        int availableItems = 0;
        int unpurchasedItems = 0;
        
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                PurchaseHistory history = itemPurchaseHistory.get(itemName);
                if (history == null || history.transactions.isEmpty()) {
                    // Item has never been purchased - don't count as available (likely unprofitable)
                    unpurchasedItems++;
                    Logger.info("Item " + itemName + ": unpurchased (likely unprofitable at current profit target)");
                } else {
                    // Item has been purchased - check remaining buy limit
                    int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                    if (remaining > 0) {
                        availableItems++;
                        Logger.info("Item " + itemName + ": purchased, " + remaining + " remaining");
                    } else {
                        Logger.info("Item " + itemName + ": purchased, at buy limit");
                    }
                }
            }
        }
        
        Logger.info("Found " + availableItems + " items available for purchase (" + unpurchasedItems + " unpurchased/possibly unprofitable)");
        
        // If we have enough items, restart the script
        if (availableItems >= MIN_ITEMS_FOR_LOGIN) {
            Logger.info("Enough items available! Restarting script with " + availableItems + " available items.");
            handleBuyLimitRefresh();
            return 1000;
        }
        
        // Check if we have any alchable items in inventory (in case we logged back in with items)
        List<Item> alchableItems = getAlchableItems();
        if (!alchableItems.isEmpty()) {
            Logger.info("Found " + alchableItems.size() + " alchable items in inventory after re-login - restarting script");
            handleBuyLimitRefresh();
            return 1000;
        }
        
        // Not enough items, calculate new timer and log out again
        Logger.info("Not enough items available yet. Calculating new logout timer...");
        calculatedLogoutTime = calculateNextBuyLimitRefresh();
        logoutTimerSet = true;
        
        if (org.dreambot.api.Client.logout()) {
            long waitTime = calculatedLogoutTime - System.currentTimeMillis();
            Logger.info("Logged out again. DreamBot will auto-login in " + formatTime(waitTime));
            return (int) Math.max(60000, waitTime - 30000); // Wait until 30 seconds before calculated time
        }
        
        return 5000;
    }
    
    // Removed: API Price Management Methods - using manual prices only
    

    
    /**
     * Updates which items are eligible for purchase based on buy limits
     */
    private void updatePurchaseEligibility() {
        int eligibleCount = 0;
        
        // Check if we're on a members world
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        // Logger.info("=== DEBUG: Updating purchase eligibility ===");
        // Logger.info("World type: " + (isMembersWorld ? "Members" : "F2P"));
        
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                boolean eligible = remaining > 0;
                itemEligibleForPurchase.put(itemName, eligible);
                
                // Logger.info("Item " + itemName + ": buyLimit=" + itemData.buyLimit + ", remaining=" + remaining + ", eligible=" + eligible);
                
                if (eligible) {
                    eligibleCount++;
                } else {
                    // Logger.info("  -> NOT ELIGIBLE: buy limit reached");
                }
            }
        }
        
        // Logger.info("Updated purchase eligibility: " + eligibleCount + " items eligible for purchase");
        // Logger.info("=== END DEBUG ===");
    }
    
    /**
     * Checks if we need to buy items from G.E. (when out of items or timer expired)
     */
    private boolean shouldCheckGEForItems() {
        // Check if enough time has passed since last G.E. check
        long timeSinceLastCheck = System.currentTimeMillis() - lastGECheckTime;
        if (timeSinceLastCheck < GECheck_INTERVAL) {
            return false;
        }

        Logger.info("G.E. check timer expired (" + (timeSinceLastCheck/1000) + "s) - checking G.E.");
        lastGECheckTime = System.currentTimeMillis();
        return true;
    }
    
    /**
     * Checks if we should save purchase history (every 5 minutes)
     */
    private boolean shouldSavePurchaseHistory() {
        long now = System.currentTimeMillis();
        return (now - lastPurchaseHistorySave) > PURCHASE_HISTORY_SAVE_INTERVAL;
    }
    
    /**
     * Checks if we should cleanup old pending offers (every 10 minutes)
     */
    private boolean shouldCleanupPendingOffers() {
        long now = System.currentTimeMillis();
        return (now - lastPendingOfferCleanup) > PENDING_OFFER_CLEANUP_INTERVAL;
    }
    
    /**
     * Checks if we should cleanup old transactions from file (every 15 minutes)
     */
    private boolean shouldCleanupFile() {
        long now = System.currentTimeMillis();
        return (now - lastFileCleanup) > FILE_CLEANUP_INTERVAL;
    }
    
    /**
     * Cleans up old pending offers that are no longer valid
     */
    private void cleanupOldPendingOffers() {
        long currentTime = System.currentTimeMillis();
        List<String> toRemove = new ArrayList<>();
        int removedCount = 0;

        for (Map.Entry<String, PendingOffer> entry : pendingOffers.entrySet()) {
            PendingOffer offer = entry.getValue();
            if (offer != null) {
                long age = currentTime - offer.timestamp;
                if (age > 300000) { // 5 minutes
                    toRemove.add(entry.getKey());
                    removedCount++;
                }
            }
        }

        for (String key : toRemove) {
            pendingOffers.remove(key);
        }

        Logger.info("Cleaned up " + removedCount + " old pending offers");
    }
    
    /**
     * Checks if an item is eligible for purchase
     */
    public boolean isItemEligibleForPurchase(String itemName) {
        return itemEligibleForPurchase.getOrDefault(itemName, false);
    }
    

    

    

    
    /**
     * Prints out the most profitable items based on alch price vs average price (including nature rune cost)
     */
    private void printProfitableItems() {
        // Check if we're on a members world
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        Logger.info("=== TOP 3 PROFITABLE ITEMS ===");
        Logger.info("World type: " + (isMembersWorld ? "Members" : "F2P"));
        Logger.info("Nature rune price: " + natureRuneHighPrice + " gp");
        
        // Create a list of items with profit data (filtered by membership)
        java.util.List<ProfitItem> profitItems = new ArrayList<>();
        
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int alchValue = itemData.highAlchValue;
                int avgPrice = getItemAveragePrice(itemName); // This now contains average price
                int natureCost = natureRuneHighPrice;
                int grossProfit = alchValue - avgPrice;
                int netProfit = grossProfit - natureCost;
                int buyLimit = itemData.buyLimit;
                int purchased = getTotalPurchased(itemName);
                int remaining = getRemainingBuyLimit(itemName, buyLimit);
                boolean eligible = isItemEligibleForPurchase(itemName);
                
                profitItems.add(new ProfitItem(itemName, alchValue, avgPrice, natureCost, netProfit, buyLimit, purchased, remaining, eligible));
            }
        }
        
        // Sort by net profit (highest first)
        profitItems.sort((a, b) -> Integer.compare(b.netProfit, a.netProfit));
        
        // Show top 3 most profitable eligible items
        // Logger.info("TOP 3 MOST PROFITABLE ELIGIBLE ITEMS:");
        int count = 0;
        for (ProfitItem item : profitItems) {
            if (item.eligible && count < 3) {
                // Logger.info("- " + item.name + ": " + item.netProfit + " gp net profit (alch: " + item.alchValue + ", avg: " + item.lowPrice + ", nature: " + item.natureCost + ", remaining: " + item.remaining + ")");
                count++;
            }
        }
        
        // Logger.info("=== END PROFITABLE ITEMS ANALYSIS ===");
    }
    
    /**
     * Helper class for profit analysis
     */
    private static class ProfitItem {
        public final String name;
        public final int alchValue;
        public final int lowPrice;
        public final int natureCost;
        public final int netProfit;
        public final int buyLimit;
        public final int purchased;
        public final int remaining;
        public final boolean eligible;
        
        public ProfitItem(String name, int alchValue, int lowPrice, int natureCost, int netProfit, int buyLimit, int purchased, int remaining, boolean eligible) {
            this.name = name;
            this.alchValue = alchValue;
            this.lowPrice = lowPrice;
            this.natureCost = natureCost;
            this.netProfit = netProfit;
            this.buyLimit = buyLimit;
            this.purchased = purchased;
            this.remaining = remaining;
            this.eligible = eligible;
        }
    }
    
    // Item Database Utility Methods
    
    /**
     * Gets item data from our database
     */
    public static ItemData getItemData(String itemName) {
        return ITEM_DATABASE.get(itemName);
    }
    
    /**
     * Gets high-alch value for an item from our database
     */
    public static int getHighAlchValue(String itemName) {
        ItemData data = ITEM_DATABASE.get(itemName);
        return data != null ? data.highAlchValue : 0;
    }
    
    /**
     * Gets buy limit for an item from our database
     */
    public static int getBuyLimit(String itemName) {
        ItemData data = ITEM_DATABASE.get(itemName);
        return data != null ? data.buyLimit : 0;
    }
    
    /**
     * Gets maximum profit target for an item from our database
     */
    public static int getMaxProfit(String itemName) {
        ItemData data = ITEM_DATABASE.get(itemName);
        return data != null ? data.maxProfit : 500; // Default to 500 if not found
    }
    

    
    /**
     * Gets all item names in our database
     */
    public static String[] getAllItemNames() {
        return ITEM_DATABASE.keySet().toArray(new String[0]);
    }
    
    /**
     * Gets items sorted by profit potential (high-alch value)
     */
    public static String[] getItemsByProfit() {
        return ITEM_DATABASE.entrySet().stream()
            .sorted((e1, e2) -> Integer.compare(e2.getValue().maxProfit, e1.getValue().maxProfit))
            .map(e -> e.getKey())
            .toArray(String[]::new);
    }
    
    /**
     * Gets items filtered by membership status
     * @param includeMembers Whether to include members items
     * @return Array of item names filtered by membership
     */
    public static String[] getItemsByMembership(boolean includeMembers) {
        return ITEM_DATABASE.entrySet().stream()
            .filter(e -> includeMembers || !e.getValue().members) // Include all items if members world, only F2P items if F2P world
            .sorted((e1, e2) -> Integer.compare(e2.getValue().maxProfit, e1.getValue().maxProfit))
            .map(e -> e.getKey())
            .toArray(String[]::new);
    }
    


    // Removed: OSRS Wiki API methods - using manual prices only
    
    // Lookup average price from manual input
    private int getItemAveragePrice(String itemName) {
        return itemPurchasePrices.getOrDefault(itemName, 0);
    }
    
    /**
     * Updates nature rune price using DreamBot's LivePrices API
     */
    private void updateNatureRunePrice() {
        try {
            int newPrice = LivePrices.get("Nature rune");
            if (newPrice > 0) {
                natureRuneHighPrice = newPrice;
                Logger.info("Updated nature rune price to: " + natureRuneHighPrice + " gp");
            } else {
                Logger.warn("Could not get nature rune price from LivePrices, using default: " + natureRuneHighPrice + " gp");
            }
        } catch (Exception e) {
            Logger.warn("Error getting nature rune price from LivePrices: " + e.getMessage() + ", using default: " + natureRuneHighPrice + " gp");
        }
    }
    
    /**
     * Updates items to try list if needed (after purchases that might affect buy limits)
     */
    private void updateItemsToTryIfNeeded() {
        // Check if any items in the current list have reached their buy limits
        boolean needsUpdate = false;
        List<String> itemsToRemove = new ArrayList<>();
        
        for (String itemName : new ArrayList<>(itemsToTry)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                if (remaining <= 0) {
                    needsUpdate = true;
                    itemsToRemove.add(itemName);
                    Logger.info("Item " + itemName + " reached buy limit, will be removed from items to try list");
                }
            }
        }
        
        if (needsUpdate) {
            Logger.info("Updating items to try list due to buy limit changes");
            
            // Remove items that have reached their buy limits
            for (String itemName : itemsToRemove) {
                itemsToTry.remove(itemName);
            }
            
            // Adjust the itemsTriedThisRound counter to account for removed items
            // If we've tried more items than are now available, reduce the counter
            int currentItemsAvailable = itemsToTry.size();
            if (itemsTriedThisRound > currentItemsAvailable) {
                int adjustment = itemsTriedThisRound - currentItemsAvailable;
                itemsTriedThisRound = currentItemsAvailable;
                Logger.info("Adjusted itemsTriedThisRound by -" + adjustment + " due to buy limit removals");
            }
            
            Logger.info("Removed " + itemsToRemove.size() + " items due to buy limits. Items remaining: " + itemsToTry.size());
        }
    }
    
    /**
     * Initializes slot 12 tracking system
     */
    private void initializeSlot12Tracking() {
        totalCasts = 0;
        totalProfit = 0;
        currentSlot12Item = null;
        currentSlot12Quantity = 0;
        lastSlot12Check = System.currentTimeMillis();
        Logger.info("Initialized slot 12 tracking system");
    }
    
    /**
     * Updates slot 12 tracking and detects casts
     */
    private void updateSlot12Tracking() {
        Item slot12Item = Inventory.getItemInSlot(12);
        
        if (slot12Item == null) {
            // No item in slot 12
            if (currentSlot12Item != null) {
                Logger.info("Slot 12 is now empty (was: " + currentSlot12Item + " x" + currentSlot12Quantity + ")");
            }
            currentSlot12Item = null;
            currentSlot12Quantity = 0;
            return;
        }
        
        String itemName = slot12Item.getName();
        int quantity = slot12Item.getAmount();
        
        // Skip coins and nature runes
        if (itemName.equalsIgnoreCase("Coins") || itemName.equalsIgnoreCase("Nature rune")) {
            currentSlot12Item = null;
            currentSlot12Quantity = 0;
            return;
        }
        
        // Check if this is a new item in slot 12
        if (!itemName.equals(currentSlot12Item)) {
            Logger.info("New item in slot 12: " + itemName + " x" + quantity + " (was: " + currentSlot12Item + ")");
            currentSlot12Item = itemName;
            currentSlot12Quantity = quantity;
            return;
        }
        
        // Check if quantity decreased (indicating a cast)
        if (quantity < currentSlot12Quantity) {
            int castsPerformed = currentSlot12Quantity - quantity;
            totalCasts += castsPerformed;
            
            // Calculate profit for this cast
            int alchValue = getHighAlchValue(itemName);
            int purchasePrice = getItemPurchasePrice(itemName);
            int natureCost = natureRuneHighPrice;
            int profitPerCast = alchValue - purchasePrice - natureCost;
            int totalProfitFromCasts = profitPerCast * castsPerformed;
            totalProfit += totalProfitFromCasts;
            
            Logger.info("*** DETECTED " + castsPerformed + " cast(s) of " + itemName + " (total casts: " + totalCasts + ", profit: +" + totalProfitFromCasts + "gp) ***");
            
            // Update quantity
            currentSlot12Quantity = quantity;
        } else if (quantity > currentSlot12Quantity) {
            // Quantity increased (new items added)
            Logger.info("Quantity increased in slot 12: " + itemName + " x" + quantity + " (was: " + currentSlot12Quantity + ")");
            currentSlot12Quantity = quantity;
        }
        
        lastSlot12Check = System.currentTimeMillis();
    }
    
    /**
     * Gets the purchase price for an item (from UI input, purchase history, or G.E. history)
     */
    private int getItemPurchasePrice(String itemName) {
        if (justAlchMode) {
            return itemPurchasePrices.getOrDefault(itemName, 0);
        } else {
            // First try purchase history (for items bought during this session)
            int avgPrice = getAveragePrice(itemName);
            if (avgPrice > 0) {
                return avgPrice;
            }
            
            // If no purchase history, try G.E. history for items already in inventory
            int geHistoryPrice = getPriceFromGEHistory(itemName);
            if (geHistoryPrice > 0) {
                Logger.info("Found price for " + itemName + " in G.E. history: " + geHistoryPrice + " gp");
                return geHistoryPrice;
            }
            
            // Fallback to 0 if no price found
            Logger.info("No price found for " + itemName + " in purchase history or G.E. history");
            return 0;
        }
    }
    
    /**
     * Gets the price of an item from G.E. history (for items already in inventory)
     */
    private int getPriceFromGEHistory(String itemName) {
        try {
            // Get the current market price as a fallback
            int marketPrice = LivePrices.get(itemName);
            if (marketPrice > 0) {
                Logger.info("Using market price for " + itemName + ": " + marketPrice + " gp");
                return marketPrice;
            }
        } catch (Exception e) {
            Logger.warn("Error getting market price for " + itemName + ": " + e.getMessage());
        }
        
        return 0;
    }
    
    /**
     * Restocks nature runes from the Grand Exchange
     */
    private boolean restockNatureRunes() {
        Logger.info("Attempting to restock nature runes...");
        
        // Note: G.E. should already be open when this method is called
        if (!GrandExchange.isOpen()) {
            Logger.warn("Grand Exchange not open for nature rune restock");
            return false;
        }
        
        // Check if we have any completed nature rune orders
        if (collectCompletedItems()) {
            Logger.info("Collected completed nature rune orders");
            Sleep.sleep(500, 1000);
        }
        
        // Check if we already have a nature rune order pending
        boolean hasPendingNatureRuneOrder = false;
        for (PendingOffer offer : pendingOffers.values()) {
            if (offer.itemName.equals("Nature rune")) {
                hasPendingNatureRuneOrder = true;
                Logger.info("Found existing nature rune order: " + offer.quantity + " @ " + offer.pricePerItem + "gp");
                break;
            }
        }
        
        if (hasPendingNatureRuneOrder) {
            Logger.info("Nature rune order already pending, waiting for completion...");
            return true; // Consider it successful since we have an order pending
        }
        
        // Check if we have an available G.E. slot (only count slots we can actually use)
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3; // Check world type for membership
        int availableSlots = 0;
        
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item == null || item.getName() == null || item.getName().isEmpty() || item.getName().equals("null")) {
                availableSlots++;
            }
        }
        
        if (availableSlots <= 0) {
            Logger.warn("No available G.E. slots for nature rune order (checked " + maxSlots + " slots)");
            
            // Try to cancel one of the existing orders to make room for nature runes
            Logger.info("Attempting to cancel one order to make room for nature runes...");
            boolean cancelledAnOrder = false;
            
            for (int slot = 0; slot < maxSlots; slot++) {
                GrandExchangeItem item = items[slot];
                if (item != null && item.getName() != null && !item.getName().isEmpty() && !item.getName().equals("null")) {
                    String itemName = item.getName();
                    Logger.info("Cancelling order for " + itemName + " in slot " + slot + " to make room for nature runes");
                    
                    if (GrandExchange.cancelOffer(slot)) {
                        Sleep.sleep(500, 1000);
                        cancelledAnOrder = true;
                        
                        // Collect any items that were completed before cancellation
                        if (GrandExchange.isReadyToCollect()) {
                            GrandExchange.collect();
                            Sleep.sleep(500, 1000);
                        }
                        
                        Logger.info("Successfully cancelled " + itemName + " order to make room for nature runes");
                        break; // Only cancel one order
                    } else {
                        Logger.warn("Failed to cancel " + itemName + " order in slot " + slot);
                    }
                }
            }
            
            if (!cancelledAnOrder) {
                Logger.warn("Failed to cancel any orders to make room for nature runes");
                return false;
            }
            
            // Collect all completed items after cancellation
            Logger.info("Collecting all completed items after cancellation...");
            boolean collectedItems = false;
            while (GrandExchange.isReadyToCollect()) {
                GrandExchange.collect();
                Sleep.sleep(500, 1000);
                collectedItems = true;
            }
            if (collectedItems) {
                Logger.info("Collected completed items after cancellation");
                Sleep.sleep(1000, 2000); // Give time for collection to complete
            }
            
            // Re-check available slots after cancellation and collection
            items = GrandExchange.getItems();
            availableSlots = 0;
            for (int slot = 0; slot < maxSlots; slot++) {
                GrandExchangeItem item = items[slot];
                if (item == null || item.getName() == null || item.getName().isEmpty() || item.getName().equals("null")) {
                    availableSlots++;
                }
            }
            
            if (availableSlots <= 0) {
                Logger.warn("Still no available slots after cancelling an order and collecting items");
                return false;
            }
            
            Logger.info("Found " + availableSlots + " available G.E. slots after cancelling an order and collecting items");
        }
        
        Logger.info("Found " + availableSlots + " available G.E. slots (out of " + maxSlots + " accessible slots)");
        
        // Final collection check to ensure we have up-to-date inventory and cash
        Logger.info("Performing final collection check before nature rune calculation...");
        boolean finalCollection = false;
        while (GrandExchange.isReadyToCollect()) {
            GrandExchange.collect();
            Sleep.sleep(500, 1000);
            finalCollection = true;
        }
        if (finalCollection) {
            Logger.info("Collected additional items during final collection check");
            Sleep.sleep(1000, 2000); // Give time for collection to complete
        }
        
        // Calculate how many nature runes to buy based on inventory and cash
        int currentNatureRunes = Inventory.count("Nature rune");
        int itemsToAlch = Inventory.count(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        
        // Get current cash
        int currentCash = Inventory.count("Coins");
        
        // Calculate target quantity based on items to alch (with some buffer)
        int targetQuantity = Math.max(itemsToAlch * 2, 100); // At least 100, or 2x items to alch
        
        // For players with over 10M cash, ensure minimum 3000 nature runes
        if (currentCash >= 10000000) {
            targetQuantity = Math.max(targetQuantity, 3000);
            Logger.info("Player has over 10M cash - ensuring minimum 3000 nature runes");
        }
        
        // Limit based on cash (don't spend more than 20% of cash on nature runes)
        int maxAffordableQuantity = (int)(currentCash * 0.2 / natureRuneHighPrice);
        
        // Limit based on buy limit
        int buyLimit = 10000; // Nature runes have a 10k buy limit per 4 hours
        int totalPurchased = getTotalPurchased("Nature rune");
        int remainingBuyLimit = Math.max(0, buyLimit - totalPurchased);
        
        // Calculate final quantity (minimum of all limits)
        int quantityToBuy = Math.min(targetQuantity, maxAffordableQuantity);
        quantityToBuy = Math.min(quantityToBuy, remainingBuyLimit);
        
        if (quantityToBuy <= 0) {
            if (remainingBuyLimit <= 0) {
                Logger.warn("Cannot buy more nature runes - buy limit reached (purchased: " + totalPurchased + "/" + buyLimit + ")");
            } else if (maxAffordableQuantity <= 0) {
                Logger.warn("Cannot afford nature runes - insufficient cash (cash: " + currentCash + "gp, max affordable: " + maxAffordableQuantity + ")");
            } else {
                Logger.warn("Cannot buy nature runes - no items to alch");
            }
            return false;
        }
        
        // Use current market price + 10 coins to ensure quick purchase
        int targetPrice = natureRuneHighPrice + 10;
        
        Logger.info("Nature rune restock calculation:");
        Logger.info("  - Items to alch: " + itemsToAlch);
        Logger.info("  - Current cash: " + currentCash + "gp");
        Logger.info("  - Target quantity: " + targetQuantity);
        Logger.info("  - Max affordable: " + maxAffordableQuantity);
        Logger.info("  - Remaining buy limit: " + remainingBuyLimit);
        Logger.info("  - Final quantity: " + quantityToBuy);
        Logger.info("  - Target price: " + targetPrice + "gp (market: " + natureRuneHighPrice + "gp + 10gp)");
        
        if (GrandExchange.buyItem("Nature rune", quantityToBuy, targetPrice)) {
            // Track this as a pending offer
            String offerKey = "Nature rune_" + System.currentTimeMillis();
            pendingOffers.put(offerKey, new PendingOffer("Nature rune", quantityToBuy, targetPrice, -1));
            Logger.info("Successfully placed nature rune order: " + quantityToBuy + " @ " + targetPrice + "gp each");
            return true;
        } else {
            Logger.warn("Failed to place nature rune order");
            return false;
        }
    }
    
    /**
     * Handles the Just Alch state - only alch remaining items and logout when done
     */
    private int handleJustAlchState() {
        Logger.info("=== JUST ALCH MODE - FINISHING REMAINING ITEMS ===");
        
        // Check if we have any alchable items
        List<Item> alchableItems = getAlchableItems();
        
        if (alchableItems.isEmpty()) {
            Logger.info("No more items to alch. Logging out and stopping script.");
            savePurchaseHistory();
            
            // Logout the player before stopping
            Logger.info("Logging out player...");
            try {
                // Close any open interfaces first
                if (GrandExchange.isOpen()) {
                    GrandExchange.close();
                    Sleep.sleep(500, 1000);
                }
                
                // Close bank if open
                if (org.dreambot.api.methods.container.impl.bank.Bank.isOpen()) {
                    org.dreambot.api.methods.container.impl.bank.Bank.close();
                    Sleep.sleep(500, 1000);
                }
                
                // Use DreamBot's built-in logout method
                Logger.info("Using DreamBot's logout method...");
                if (org.dreambot.api.Client.logout()) {
                    Logger.info("Successfully logged out player");
                    Sleep.sleep(2000, 3000);
                } else {
                    Logger.warn("Failed to logout using DreamBot method");
                }
                
            } catch (Exception e) {
                Logger.warn("Error during logout: " + e.getMessage());
            }
            
            return -1; // Stop the script
        }
        
        // Alch items
        if (alchInventory()) {
            return 1200 + random.nextInt(400);
        }
        
        return 1000;
    }
    
    /**
     * Handles the state when all items have hit their buy limits
     * First alchs all items, then places final orders, then transitions to STATUS_CHECK
     */
    private int handleBuyLimitExhaustedState() {
        Logger.info("=== BUY LIMIT EXHAUSTED - ALCING ALL ITEMS FIRST ===");
        
        // Force save purchase history before proceeding
        Logger.info("Force saving purchase history before proceeding to final orders...");
        savePurchaseHistory();
        
        // Reset final orders attempts counter
        finalOrdersAttempts = 0;
        
        // Check if we have items to alch first
        List<Item> alchableItems = getAlchableItems();
        
        if (!alchableItems.isEmpty()) {
            Logger.info("Found " + alchableItems.size() + " items to alch before placing final orders");
            currentState = ScriptState.ALCHING;
            return 1000;
        }
        
        // No items to alch, proceed with final orders
        Logger.info("No items to alch - proceeding with final orders");
        currentState = ScriptState.FINAL_ORDERS;
        return 1000;
    }
    
    /**
     * Handles placing final orders after all items are alched
     */
    private int handleFinalOrdersPlacement() {
        Logger.info("=== PLACING FINAL ORDERS ===");
        
        // Safety check to prevent infinite loops
        finalOrdersAttempts++;
        if (finalOrdersAttempts > MAX_FINAL_ORDERS_ATTEMPTS) {
            Logger.warn("Exceeded maximum final orders attempts (" + MAX_FINAL_ORDERS_ATTEMPTS + "), transitioning to STATUS_CHECK");
            currentState = ScriptState.STATUS_CHECK;
            finalOrdersAttempts = 0; // Reset for next cycle
            return 1000;
        }
        
        // First, cancel all current orders
        if (!GrandExchange.isOpen()) {
            Logger.info("Opening Grand Exchange to cancel orders (attempt " + finalOrdersAttempts + "/" + MAX_FINAL_ORDERS_ATTEMPTS + ")...");
            if (GrandExchange.open()) {
                Sleep.sleep(1000, 2000);
                return 1000;
            } else {
                Logger.warn("Failed to open Grand Exchange, will try again");
                return 2000;
            }
        }
        
        // Cancel all purchase orders
        if (cancelAllPurchaseOrders()) {
            Logger.info("Successfully cancelled all purchase orders");
        }
        
        // Wait for G.E. interface to update after collection
        Logger.info("Waiting for G.E. interface to update after collection...");
        Sleep.sleep(2000, 3000);
        
        // Place weighted final orders to spend available GP across items
        Logger.info("Placing weighted final orders to utilize available GP across highest-profit items...");
        int ordersPlaced = placeWeightedFinalOrders();
        Logger.info("Placed " + ordersPlaced + " weighted final orders.");
        
        // Force save purchase history after placing final orders
        Logger.info("Force saving purchase history after placing final orders...");
        savePurchaseHistory();
        
        // Close Grand Exchange and transition to STATUS_CHECK
        GrandExchange.close();
        currentState = ScriptState.STATUS_CHECK;
        finalOrdersAttempts = 0; // Reset counter
        Logger.info("Entering STATUS_CHECK mode - monitoring for buy limit refresh every minute");
        
        return 1000;
    }

    /**
     * Handles the setup state - shows dialog and initializes the script
     */
    private int handleSetupState() {
        // Still in setup, wait for user input
        return 500;
    }

    /**
     * Syncs pending offers with actual G.E. state to prevent tracking mismatches
     */
    private void syncPendingOffersWithGE() {
        if (!GrandExchange.isOpen()) {
            return;
        }
        
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3;
        
        // Create a set of items that actually exist in G.E.
        Set<String> actualGEItems = new HashSet<>();
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item != null && item.getName() != null && !item.getName().isEmpty() && !item.getName().equals("null")) {
                actualGEItems.add(item.getName());
            }
        }
        
        // Remove any pending offers that no longer exist in G.E.
        List<String> toRemove = new ArrayList<>();
        for (Map.Entry<String, PendingOffer> entry : pendingOffers.entrySet()) {
            String itemName = entry.getKey();
            if (!actualGEItems.contains(itemName)) {
                toRemove.add(itemName);
                Logger.info("Removing stale pending offer for " + itemName + " (no longer in G.E.)");
            }
        }
        
        for (String itemName : toRemove) {
            pendingOffers.remove(itemName);
        }
        
        if (!toRemove.isEmpty()) {
            Logger.info("Cleaned up " + toRemove.size() + " stale pending offers");
        }
    }
    
    /**
     * Gets the actual number of active offers by checking G.E. state
     */
    private int getActualActiveOffers() {
        if (!GrandExchange.isOpen()) {
            return 0;
        }
        
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3;
        int activeCount = 0;
        
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item != null && item.getName() != null && !item.getName().isEmpty() && !item.getName().equals("null")) {
                activeCount++;
            }
        }
        
        return activeCount;
    }

    /**
     * Gets all alchable items in inventory (excluding coins and nature runes)
     */
    private List<Item> getAlchableItems() {
        return Inventory.all(item ->
            item != null &&
            !item.getName().equalsIgnoreCase("Coins") &&
            !item.getName().equalsIgnoreCase("Nature rune")
        );
    }

    /**
     * Places orders to reach maximum active offers (8 for members, 3 for F2P)
     */
    private boolean placeOrdersToReachThree() {
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        int maxSlots = isMembersWorld ? 8 : 3;
        int ordersNeeded = maxSlots - getActualActiveOffers();
        if (ordersNeeded <= 0) return false;
        
        Logger.info("Have " + getActualActiveOffers() + " active offers, need " + ordersNeeded + " more to reach " + maxSlots + " (" + (isMembersWorld ? "Members" : "F2P") + " world)");
        
        List<String> thisRoundOrdered = new ArrayList<>();
        int ordersPlaced = 0;
        int consecutiveFailures = 0; // Track consecutive failures to detect when we can't afford items
        
        for (int i = 0; i < ordersNeeded; i++) {
            String nextItem = getNextItemToTry();
            if (nextItem == null) {
                Logger.info("No more items to try at " + currentProfitTarget + "gp profit target");
                
                // Try to reduce profit target
                if (currentProfitTarget > minProfitTarget) {
                    reduceProfitTarget();
                    updateItemsToTry();
                    String newItem = getNextItemToTry();
                    if (newItem != null) {
                        Logger.info("Trying " + newItem + " with reduced profit target " + currentProfitTarget + "gp");
                        nextItem = newItem;
                    } else {
                        Logger.warn("No items available even with reduced profit target");
                        currentState = ScriptState.BUY_LIMIT_EXHAUSTED;
                        return false;
                    }
                } else {
                    Logger.warn("Reached minimum profit target with no items available");
                    currentState = ScriptState.BUY_LIMIT_EXHAUSTED;
                    return false;
                }
            }

            Logger.info("Attempting to place order for " + nextItem + " (attempt " + (i + 1) + "/" + ordersNeeded + ", items tried: " + itemsTriedThisRound + ")");
            
            if (placeBuyOfferWithProfitTarget(nextItem)) {
                thisRoundOrdered.add(nextItem);
                ordersPlaced++;
                itemsTriedThisRound++;
                consecutiveFailures = 0; // Reset failure counter on success
                Sleep.sleep(500, 1000);
            } else {
                itemsTriedThisRound++;
                consecutiveFailures++;
                
                // If we've failed to place orders for 5 consecutive items, we likely can't afford any more
                if (consecutiveFailures >= 5) {
                    Logger.warn("Failed to place orders for " + consecutiveFailures + " consecutive items - likely insufficient GP. Transitioning to alching.");
                    currentState = ScriptState.ALCHING;
                    return false;
                }
            }
        }

        if (!thisRoundOrdered.isEmpty()) {
            Logger.info("Placed " + ordersPlaced + " orders (wanted " + ordersNeeded + "), waiting for items to buy...");
            lastOrderTime = System.currentTimeMillis();
            return true;
        }
        
        return false;
    }

    /**
     * Calculates the maximum quantity of an item we can afford to buy
     * @param pricePerItem The price per item
     * @return Maximum quantity we can afford, or 0 if we can't afford any
     */
    private int calculateMaxAffordableQuantity(int pricePerItem) {
        if (pricePerItem <= 0) {
            return 0;
        }
        
        // Get current cash
        int currentCash = Inventory.count("Coins");
        
        // Reserve some cash for nature runes and other expenses (keep 10% of cash as buffer)
        int reservedCash = (int)(currentCash * 0.1);
        int availableCash = currentCash - reservedCash;
        
        if (availableCash <= 0) {
            // Logger.info("DEBUG: No available cash after reserving " + reservedCash + "gp (total cash: " + currentCash + "gp)");
            return 0;
        }
        
        int maxQuantity = availableCash / pricePerItem;
        
        // Logger.info("DEBUG: Cash calculation - total: " + currentCash + "gp, reserved: " + reservedCash + "gp, available: " + availableCash + "gp, max quantity at " + pricePerItem + "gp each: " + maxQuantity);
        
        return maxQuantity;
    }
    
    /**
     * Gets the actual price paid from the Grand Exchange for a completed order
     */
    private int getActualPriceFromGE(String itemName) {
        if (!GrandExchange.isOpen()) {
            return 0;
        }
        
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3;
        
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item != null && item.getName() != null && item.getName().equals(itemName)) {
                // Check if this is a completed buy offer (has a price and is finished)
                int price = item.getPrice();
                if (price > 0 && item.getStatus() != null) {
                    Logger.info("Found actual price for " + itemName + " in slot " + slot + ": " + price + " gp (status: " + item.getStatus() + ")");
                    return price;
                }
            }
        }
        
        Logger.info("Could not find actual price for " + itemName + " in G.E.");
        return 0;
    }

    /**
     * Places a final buy offer with an explicit quantity (ignores 4-hour purchase history)
     */
    private boolean placeFinalBuyOfferWithQuantity(String itemName, int quantityToBuy, int targetPrice) {
        if (quantityToBuy <= 0) {
            return false;
        }
        // Find available slot
        int availableSlot = -1;
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3;

        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item == null || item.getName() == null || item.getName().isEmpty() || item.getName().equals("null")) {
                availableSlot = slot;
                break;
            }
        }

        if (availableSlot == -1) {
            // Logger.info("DEBUG: No available slot for explicit-quantity final order: " + itemName);
            return false;
        }

        if (GrandExchange.buyItem(itemName, quantityToBuy, targetPrice)) {
            // Reset G.E. check timer to maximum when a final order is placed
            lastGECheckTime = System.currentTimeMillis();
            Logger.info("Reset G.E. check timer after placing final order for " + itemName);
            
            pendingOffers.put(itemName, new PendingOffer(itemName, quantityToBuy, targetPrice, availableSlot));
            Logger.info("Placed final buy offer (explicit qty) for " + itemName + ": " + quantityToBuy + " @ " + targetPrice + "gp");
            return true;
        }

        Logger.info("Failed to place final buy offer (explicit qty) for " + itemName);
        return false;
    }

    /**
     * Distributes available cash across top items by profit weight and places final orders up to available G.E. slots.
     * Returns number of orders placed.
     */
    private int placeWeightedFinalOrders() {
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        int maxSlots = isMembersWorld ? 8 : 3;
        GrandExchangeItem[] items = GrandExchange.getItems();
        int availableSlots = 0;
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem geItem = items[slot];
            if (geItem == null || geItem.getName() == null || geItem.getName().isEmpty() || geItem.getName().equals("null")) {
                availableSlots++;
            }
        }
        if (availableSlots <= 0) {
            Logger.info("No available G.E. slots for weighted final orders.");
            return 0;
        }

        int totalBudget = Inventory.count("Coins");
        if (totalBudget <= 0) {
            Logger.info("No GP available for weighted final orders.");
            return 0;
        }

        // Build candidate list sorted by profit (maxProfit desc), filtered by membership and valid target price
        java.util.List<String> candidates = new java.util.ArrayList<>();
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData d = getItemData(itemName);
            if (d == null) continue;
            int profitTarget = d.maxProfit;
            int targetPrice = d.highAlchValue - profitTarget - natureRuneHighPrice;
            if (targetPrice > 0) {
                candidates.add(itemName);
            }
        }
        candidates.sort((a, b) -> Integer.compare(getMaxProfit(b), getMaxProfit(a)));

        // Take top 8 items for members, top 3 for F2P - ignore buy limits completely
        int maxItems = isMembersWorld ? 8 : 3;
        if (candidates.size() > maxItems) {
            candidates = new java.util.ArrayList<>(candidates.subList(0, maxItems));
            Logger.info("Taking top " + maxItems + " most profitable items (" + (isMembersWorld ? "Members" : "F2P") + " world)");
        }
        if (candidates.isEmpty()) {
            Logger.info("No candidates available for weighted final orders.");
            return 0;
        }

        // Simple allocation - distribute money evenly across all candidates
        java.util.Map<String, Integer> itemPrice = new java.util.HashMap<>();
        java.util.Map<String, Integer> allocatedQty = new java.util.HashMap<>();
        for (String name : candidates) {
            ItemData d = getItemData(name);
            int price = d.highAlchValue - d.maxProfit - natureRuneHighPrice;
            itemPrice.put(name, price);
            allocatedQty.put(name, 0);
            Logger.info("Item " + name + ": price=" + price + ", maxProfit=" + d.maxProfit);
        }

        // Simple even distribution - ignore buy limits completely
        Logger.info("Distributing " + totalBudget + "gp evenly across " + candidates.size() + " items");
        
        long budgetPerItem = totalBudget / candidates.size();
        Logger.info("Budget per item: " + budgetPerItem + "gp");
        
        for (String name : candidates) {
            int price = itemPrice.get(name);
            int qty = (int) (budgetPerItem / price);
            
            allocatedQty.put(name, qty);
            Logger.info("Allocated " + qty + "x " + name + " @ " + price + "gp = " + (qty * price) + "gp");
        }
        


        // Place orders - prioritize by profit if we have more items than slots
        int placed = 0;
        int maxOrdersToPlace = availableSlots;
        
        for (String name : candidates) {
            if (placed >= maxOrdersToPlace) {
                Logger.info("Reached maximum orders (" + maxOrdersToPlace + "), skipping remaining items");
                break;
            }
            
            int qty = allocatedQty.get(name);
            int price = itemPrice.get(name);
            if (qty > 0) {
                if (placeFinalBuyOfferWithQuantity(name, qty, price)) {
                    placed++;
                }
            }
        }

        // Calculate final remaining budget for logging
        long finalRemainingBudget = totalBudget;
        for (String name : candidates) {
            int qty = allocatedQty.get(name);
            int price = itemPrice.get(name);
            finalRemainingBudget -= (long) qty * price;
        }
        
        Logger.info("Even distribution final orders placed: " + placed + "/" + candidates.size() + ", budget remaining: " + finalRemainingBudget + "gp");
        return placed;
    }

    /**
     * Builds unique, descending-sorted profit bands from item maxProfit for the current world type.
     */
    private void buildProfitBands() {
        profitBands.clear();
        boolean isMembersWorld = Worlds.getCurrent().isMembers();
        java.util.Set<Integer> unique = new java.util.HashSet<>();
        for (String itemName : getItemsByMembership(isMembersWorld)) {
            ItemData d = getItemData(itemName);
            if (d != null && d.maxProfit > 0) {
                unique.add(d.maxProfit);
            }
        }
        profitBands.addAll(unique);
        profitBands.sort((a, b) -> Integer.compare(b, a));
        Logger.info("Built profit bands (desc): " + profitBands);
    }
}