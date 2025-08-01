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
    author = "Your Name",
    version = 1.0,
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
    private static final String PURCHASE_HISTORY_FILE = "purchase_history.txt";
    private static final long FOUR_HOURS_MS = 4 * 60 * 60 * 1000; // 4 hours in milliseconds
    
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
        public final int id; // OSRS Wiki item ID
        public final int highAlchValue;
        public final int buyLimit;
        public final String notes;
        
        public ItemData(String name, int id, int highAlchValue, int buyLimit, String notes) {
            this.name = name;
            this.id = id;
            this.highAlchValue = highAlchValue;
            this.buyLimit = buyLimit;
            this.notes = notes;
        }
    }
    
    private static final Map<String, ItemData> ITEM_DATABASE = new HashMap<>();
    
    static {
        // Rune items (70 buy limit)
        ITEM_DATABASE.put("Rune battleaxe", new ItemData("Rune battleaxe", 1373, 24960, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune 2h sword", new ItemData("Rune 2h sword", 1319, 38400, 70, "High volume, excellent profit"));
        ITEM_DATABASE.put("Rune full helm", new ItemData("Rune full helm", 1163, 21120, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune longsword", new ItemData("Rune longsword", 1303, 19200, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune dagger", new ItemData("Rune dagger", 1213, 4800, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune scimitar", new ItemData("Rune scimitar", 1333, 15360, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune kiteshield", new ItemData("Rune kiteshield", 1201, 32640, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune sq shield", new ItemData("Rune sq shield", 1185, 23040, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune med helm", new ItemData("Rune med helm", 1147, 11520, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune chainbody", new ItemData("Rune chainbody", 1113, 30000, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune plateskirt", new ItemData("Rune plateskirt", 1093, 38400, 70, "High volume, excellent profit"));
        ITEM_DATABASE.put("Rune platebody", new ItemData("Rune platebody", 1127, 39000, 70, "High volume, excellent profit"));
        ITEM_DATABASE.put("Rune platelegs", new ItemData("Rune platelegs", 1079, 38400, 70, "High volume, excellent profit"));
        ITEM_DATABASE.put("Rune axe", new ItemData("Rune axe", 1359, 7680, 40, "Lower buy limit, still profitable"));
        ITEM_DATABASE.put("Rune pickaxe", new ItemData("Rune pickaxe", 1275, 19200, 40, "Lower buy limit, still profitable"));
        ITEM_DATABASE.put("Rune mace", new ItemData("Rune mace", 1432, 8640, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune warhammer", new ItemData("Rune warhammer", 1347, 24900, 70, "High volume, good profit"));
        ITEM_DATABASE.put("Rune sword", new ItemData("Rune sword", 1289, 12480, 70, "High volume, good profit"));
        // Adamant items (125 buy limit)
        ITEM_DATABASE.put("Adamant kiteshield", new ItemData("Adamant kiteshield", 1199, 3264, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Adamant longsword", new ItemData("Adamant longsword", 1301, 1920, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Adamant full helm", new ItemData("Adamant full helm", 1161, 2112, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Adamant platebody", new ItemData("Adamant platebody", 1123, 9984, 125, "Higher buy limit, good profit"));
        ITEM_DATABASE.put("Adamant platelegs", new ItemData("Adamant platelegs", 1073, 3840, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Adamant battleaxe", new ItemData("Adamant battleaxe", 1371, 2496, 125, "Higher buy limit, lower profit"));
        // Mithril items (125 buy limit)
        ITEM_DATABASE.put("Mithril chainbody", new ItemData("Mithril chainbody", 1109, 1170, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Mithril platebody", new ItemData("Mithril platebody", 1121, 3120, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Mithril pickaxe", new ItemData("Mithril pickaxe", 1273, 780, 40, "Lower buy limit, lower profit"));
        ITEM_DATABASE.put("Mithril 2h sword", new ItemData("Mithril 2h sword", 1315, 1560, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Mithril platelegs", new ItemData("Mithril platelegs", 1071, 1560, 125, "Higher buy limit, lower profit"));
        // Dragonhide items (125 buy limit)
        ITEM_DATABASE.put("Green d'hide body", new ItemData("Green d'hide body", 1135, 4680, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Green d'hide chaps", new ItemData("Green d'hide chaps", 1099, 2340, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Green d'hide vambraces", new ItemData("Green d'hide vambraces", 1065, 1500, 125, "Higher buy limit, lower profit"));
    }
    
    // State system for G.E. Dynamic Alch mode
    private enum ScriptState {
        SETUP,           // Initial setup, showing dialog
        CHECK_EXISTING_ORDERS, // Check and cancel existing G.E. orders
        ALCHING,         // Ready to start alching
        GE_BUYING,       // Buying items from Grand Exchange
        NATURE_RUNE_RESTOCK, // Restocking nature runes
        BUY_LIMIT_EXHAUSTED, // All items hit buy limits, placing final orders and stopping
        JUST_ALCH        // Just alch remaining items and logout when done
    }
    private ScriptState currentState = ScriptState.SETUP;
    
    // Profit-based item selection system
    private int currentProfitTarget = 500; // Start with 500gp profit target
    private int minProfitTarget = 200; // Minimum profit target before stopping
    private int profitDecrement = 100; // Reduce profit target by 100gp each cycle
    private List<String> itemsToTry = new ArrayList<>(); // Items to try at current profit target
    private int currentItemIndex = 0; // Current item index in the list
    private int itemsTriedThisRound = 0; // Track how many items we've tried in current round
    private long lastOrderTime = 0; // Track when we last placed orders
    private long lastGECheckTime = 0; // Track when we last checked G.E. for items
    private static final long ORDER_WAIT_TIME = 30 * 1000; // 30 seconds wait after orders
    private static final long GECheck_INTERVAL = 2 * 60 * 1000; // 2 minutes between G.E. checks (changed from 3 minutes)
    

    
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
            frame.setSize(420, 420);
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
                currentState = ScriptState.ALCHING; // Go directly to alching
                frame.dispose();
                Logger.info("Just Alch mode started - using UI prices for profit calculation.");
            });
            
            JButton dynamicAlchButton = new JButton("G.E Dynamic Alch");
            dynamicAlchButton.setFont(new Font("Arial", Font.BOLD, 13));
            dynamicAlchButton.addActionListener(e -> {
                Logger.info("User clicked G.E Dynamic Alch. Collecting input values and starting profit-based system.");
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
                printProfitableItems();
                updatePurchaseEligibility();
                initializeProfitBasedSystem();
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
            case JUST_ALCH:
                // Just alch remaining items and logout when done
                return handleJustAlchState();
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
        
        // Check if we should check G.E. for items (after 2 minutes of alching)
        if (shouldCheckGEForItems()) {
            currentState = ScriptState.CHECK_EXISTING_ORDERS;
            Logger.info("Transitioning to CHECK_EXISTING_ORDERS state - need to restock items");
            return 100;
        }

        // Check if we have any alchable items
        List<Item> alchableItems = getAlchableItems();

        if (alchableItems.isEmpty()) {
            if (justAlchMode) {
                Logger.info("No alchable items found in inventory. Just Alch mode: idling.");
                return 2000;
            } else {
                Logger.info("No alchable items found in inventory. Checking existing G.E. orders.");
                currentState = ScriptState.CHECK_EXISTING_ORDERS;
                return 100;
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

        // Always ensure we have 3 orders unless we've exhausted our items list
        if (getActualActiveOffers() < 3) {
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

        // We have 3 active offers, wait for them to complete (30 seconds)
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
            Logger.info("DEBUG: No item data found for " + itemName);
            return false;
        }

        // Check buy limit
        int buyLimit = itemData.buyLimit;
        int remaining = getRemainingBuyLimit(itemName, buyLimit);
        
        Logger.info("DEBUG: Buy limit check for " + itemName + ": buy limit=" + buyLimit + ", remaining=" + remaining);
        
        if (remaining <= 0) {
            Logger.info("DEBUG: Cannot buy " + itemName + " - buy limit reached");
            return false;
        }

        // Calculate target buy price based on profit target
        int targetBuyPrice = itemData.highAlchValue - currentProfitTarget - natureRuneHighPrice;
        
        if (targetBuyPrice <= 0) {
            Logger.info("DEBUG: Target buy price too low for " + itemName + ": " + targetBuyPrice);
            return false;
        }

        // Find available slot
        int availableSlot = -1;
        GrandExchangeItem[] items = GrandExchange.getItems();
        int maxSlots = Worlds.getCurrent().isMembers() ? 8 : 3;
        
        Logger.info("DEBUG: Checking " + maxSlots + " G.E. slots for " + itemName);
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item == null) {
                Logger.info("DEBUG: Slot " + slot + " is null (available)");
                availableSlot = slot;
                break;
            } else if (item.getName() == null) {
                Logger.info("DEBUG: Slot " + slot + " has null name (available)");
                availableSlot = slot;
                break;
            } else if (item.getName().isEmpty() || item.getName().equals("null")) {
                Logger.info("DEBUG: Slot " + slot + " has empty/null name (available)");
                availableSlot = slot;
                break;
            } else {
                Logger.info("DEBUG: Slot " + slot + " has item: " + item.getName() + " (not available)");
            }
        }
        
        if (availableSlot == -1) {
            Logger.info("DEBUG: No available slot for " + itemName + " (all " + maxSlots + " slots occupied)");
            return false;
        } else {
            Logger.info("DEBUG: Found available slot " + availableSlot + " for " + itemName);
        }

        // Calculate quantity to buy (respect buy limit)
        int quantityToBuy = remaining; // Use full remaining buy limit instead of capping at 100
        
        Logger.info("DEBUG: Placing offer for " + itemName + ": " + quantityToBuy + " @ " + targetBuyPrice + "gp each (alch value: " + itemData.highAlchValue + ", target profit: " + currentProfitTarget + "gp, nature cost: " + natureRuneHighPrice + "gp)");
        
        // Place the order using the slot
        if (GrandExchange.buyItem(itemName, quantityToBuy, targetBuyPrice)) {
            Logger.info("DEBUG: Successfully placed buy offer for " + itemName + " (pending completion)");
            
            // Add to pending offers
            PendingOffer offer = new PendingOffer(itemName, quantityToBuy, targetBuyPrice, availableSlot);
            pendingOffers.put(itemName, offer);
            
            // Add to items to try list for future attempts
            if (!itemsToTry.contains(itemName)) {
                itemsToTry.add(itemName);
                Logger.info("DEBUG: Added " + itemName + " to items to try list for future attempts");
            }
            
            return true;
        }
        
        Logger.info("DEBUG: Failed to place buy offer for " + itemName);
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
        
        Logger.info("DEBUG: Checking " + maxSlots + " G.E. slots for final order: " + itemName);
        for (int slot = 0; slot < maxSlots; slot++) {
            GrandExchangeItem item = items[slot];
            if (item == null) {
                Logger.info("DEBUG: Slot " + slot + " is null (available)");
                availableSlot = slot;
                break;
            } else if (item.getName() == null) {
                Logger.info("DEBUG: Slot " + slot + " has null name (available)");
                availableSlot = slot;
                break;
            } else if (item.getName().isEmpty() || item.getName().equals("null")) {
                Logger.info("DEBUG: Slot " + slot + " has empty/null name (available)");
                availableSlot = slot;
                break;
            } else {
                Logger.info("DEBUG: Slot " + slot + " has item: " + item.getName() + " (not available)");
            }
        }
        
        if (availableSlot == -1) {
            Logger.info("DEBUG: No available slot for final order: " + itemName);
            return false;
        } else {
            Logger.info("DEBUG: Found available slot " + availableSlot + " for final order: " + itemName);
        }
        
        Logger.info("DEBUG: Placing final offer for " + itemName + ": " + buyLimit + " @ " + targetPrice + "gp each");
        
        // Place the order using the slot
        if (GrandExchange.buyItem(itemName, buyLimit, targetPrice)) {
            Logger.info("DEBUG: Successfully placed final buy offer for " + itemName + " (pending completion)");
            
            // Add to pending offers
            PendingOffer offer = new PendingOffer(itemName, buyLimit, targetPrice, availableSlot);
            pendingOffers.put(itemName, offer);
            
            return true;
        }
        
        Logger.info("DEBUG: Failed to place final buy offer for " + itemName);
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
        g.drawString("State: " + currentState.toString(), 16, y);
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
        Logger.info("=== Starting alch process ===");
        
        // Get all alchable items (excluding coins and nature runes)
        List<Item> items = Inventory.all(item ->
            item != null &&
            !item.getName().equalsIgnoreCase("Coins") &&
            !item.getName().equalsIgnoreCase("Nature rune")
        );

        Logger.info("Found " + items.size() + " alchable items in inventory:");
        for (Item item : items) {
            Logger.info("  - " + item.getName() + " (amount: " + item.getAmount() + ", slot: " + item.getSlot() + ")");
        }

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

        Logger.info("Selected item: " + lowestStack.getName() + " (amount: " + lowestStack.getAmount() + ", slot: " + lowestStack.getSlot() + ")");

        // Check if we have nature runes
        if (Inventory.count("Nature rune") <= 0) {
            Logger.info("Out of nature runes! Transitioning to nature rune restock state.");
            currentState = ScriptState.NATURE_RUNE_RESTOCK;
            return false;
        }

        // Move the selected item to slot 12 for easy alching
        if (lowestStack.getSlot() != 12) {
            Logger.info("Moving " + lowestStack.getName() + " from slot " + lowestStack.getSlot() + " to slot 12");
            
            // Use drag and drop to move item to slot 12
            if (Inventory.drag(lowestStack, 12)) {
                Logger.info("Successfully dragged item to slot 12");
                Sleep.sleep(1000, 1500); // Increased wait time for item to settle
            } else {
                Logger.warn("Failed to drag item to slot 12");
                return false;
            }
        } else {
            Logger.info("Item " + lowestStack.getName() + " already in slot 12, proceeding to alch");
        }

        // Check if we have an item in slot 12 to alch (with retry)
        Item toAlch = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            toAlch = Inventory.getItemInSlot(12);
            if (toAlch != null) {
                break;
            }
            Logger.info("Attempt " + (attempt + 1) + ": No item found in slot 12, waiting...");
            Sleep.sleep(500, 1000);
        }
        
        Logger.info("Item in slot 12: " + (toAlch != null ? toAlch.getName() + " (amount: " + toAlch.getAmount() + ")" : "null"));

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
        Logger.info("Attempting to cast High Alchemy on '" + toAlch.getName() + "'.");
        
        if (Magic.castSpell(Normal.HIGH_LEVEL_ALCHEMY)) {
            Logger.info("High Alchemy spell cast, waiting for selection...");
            Sleep.sleep(200, 400);
            
            // Click on the item in slot 12
            if (toAlch.interact("Cast")) {
                Logger.info("Successfully cast High Alchemy on " + toAlch.getName());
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
            
            Path filePath = dirPath.resolve(PURCHASE_HISTORY_FILE);
            if (Files.exists(filePath)) {
                String content = new String(Files.readAllBytes(filePath));
                String[] lines = content.split("\n");
                
                for (String line : lines) {
                    if (line.trim().isEmpty()) continue;
                    
                    String[] parts = line.split(",");
                    if (parts.length == 4) {
                        String itemName = parts[0];
                        long timestamp = Long.parseLong(parts[1]);
                        int quantity = Integer.parseInt(parts[2]);
                        int pricePerItem = Integer.parseInt(parts[3]);
                        
                        // Only load transactions from the last 4 hours
                        if (System.currentTimeMillis() - timestamp < FOUR_HOURS_MS) {
                            recordPurchase(itemName, quantity, pricePerItem);
                        }
                    }
                }
                Logger.info("Loaded purchase history from file: " + filePath);
            } else {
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
            
            Path filePath = dirPath.resolve(PURCHASE_HISTORY_FILE);
            StringBuilder sb = new StringBuilder();
            
            // Clean up old transactions before saving
            cleanupOldTransactionsFromMemory();
            
            // Save all transactions in simple CSV format: itemName,timestamp,quantity,pricePerItem
            for (Map.Entry<String, PurchaseHistory> entry : itemPurchaseHistory.entrySet()) {
                String itemName = entry.getKey();
                PurchaseHistory history = entry.getValue();
                
                for (PurchaseTransaction trans : history.transactions) {
                    sb.append(itemName).append(",")
                      .append(trans.timestamp).append(",")
                      .append(trans.quantity).append(",")
                      .append(trans.pricePerItem).append("\n");
                }
            }
            
            Files.write(filePath, sb.toString().getBytes());
            lastPurchaseHistorySave = System.currentTimeMillis(); // Update timestamp
            Logger.info("Purchase history saved to file: " + filePath);
            Logger.info("Saving purchase history to: " + filePath.toAbsolutePath());
        } catch (Exception e) {
            Logger.warn("Error saving purchase history: " + e.getMessage());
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
        
        for (Map.Entry<String, PurchaseHistory> entry : itemPurchaseHistory.entrySet()) {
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
                itemPurchaseHistory.remove(itemName);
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
            Path filePath = dirPath.resolve(PURCHASE_HISTORY_FILE);
            
            Logger.info("File cleanup: Checking file at " + filePath.toAbsolutePath());
            
            if (!Files.exists(filePath)) {
                Logger.info("No purchase history file found to clean");
                return; // No file to clean
            }
            
            // Get file size and last modified time for debugging
            long fileSize = Files.size(filePath);
            long lastModified = Files.getLastModifiedTime(filePath).toMillis();
            Logger.info("File cleanup: File size: " + fileSize + " bytes, Last modified: " + lastModified);
            
            String content = new String(Files.readAllBytes(filePath));
            String[] lines = content.split("\n");
            long cutoffTime = System.currentTimeMillis() - FOUR_HOURS_MS;
            long currentTime = System.currentTimeMillis();
            
            Logger.info("File cleanup: Current time: " + currentTime + ", Cutoff time: " + cutoffTime + " (4 hours ago)");
            Logger.info("File cleanup: Processing " + lines.length + " lines from file");
            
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
                            Logger.info("File cleanup: KEEPING line for " + parts[0] + " (age: " + ageInHours + " hours)");
                        } else {
                            // Remove this line (older than 4 hours)
                            removedCount++;
                            Logger.info("File cleanup: REMOVING line for " + parts[0] + " (age: " + ageInHours + " hours)");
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
            
            Logger.info("File cleanup: Kept " + keptCount + " lines, removed " + removedCount + " lines, invalid: " + invalidLines);
            
            if (removedCount > 0) {
                Logger.info("Cleaned up " + removedCount + " old transactions from file (kept " + keptCount + " recent ones)");
            } else {
                Logger.info("No old transactions found to clean up");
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
        PurchaseHistory history = itemPurchaseHistory.computeIfAbsent(itemName, PurchaseHistory::new);
        history.addPurchase(quantity, pricePerItem);
        Logger.info("Recorded purchase: " + quantity + "x " + itemName + " at " + pricePerItem + " gp each");
        
        // Update items to try list after recording purchase (in case item reached buy limit)
        updateItemsToTryIfNeeded();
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
        currentProfitTarget = 500;
        currentItemIndex = 0;
        itemsTriedThisRound = 0; // Reset items tried counter for new session
        updateItemsToTry(false); // Reset index for new session
        Logger.info("Initialized profit-based system with target: " + currentProfitTarget + "gp profit");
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
        
        // Get all items sorted by profit (highest alch value first) and check their profitability at current target
        Logger.info("=== DEBUG: Updating items to try at " + currentProfitTarget + "gp profit target ===");
        Logger.info("Nature rune price: " + natureRuneHighPrice + "gp");
        
        for (String itemName : getItemsByProfit()) { // Use getItemsByProfit() instead of getAllItemNames()
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int alchValue = itemData.highAlchValue;
                int targetBuyPrice = alchValue - currentProfitTarget - natureRuneHighPrice;
                boolean eligible = isItemEligibleForPurchase(itemName);
                
                Logger.info("Checking " + itemName + ": alch=" + alchValue + ", targetBuy=" + targetBuyPrice + ", eligible=" + eligible);
                
                if (targetBuyPrice > 0 && eligible) {
                    itemsToTry.add(itemName);
                    Logger.info("  -> ADDED to items to try");
                } else {
                    if (targetBuyPrice <= 0) {
                        Logger.info("  -> REJECTED: target buy price too low");
                    } else {
                        Logger.info("  -> REJECTED: not eligible for purchase");
                    }
                }
            }
        }
        
        Logger.info("Updated items to try: " + itemsToTry.size() + " items at " + currentProfitTarget + "gp profit target");
        Logger.info("=== END DEBUG ===");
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
        if (currentProfitTarget > minProfitTarget) {
            currentProfitTarget -= profitDecrement;
            Logger.info("Reduced profit target to: " + currentProfitTarget + "gp");
            itemsTriedThisRound = 0; // Reset items tried counter when profit target changes
            updateItemsToTry();
        }
    }
    
    /**
     * Determines if the script should stop
     */
    private boolean shouldStopScript() {
        // Check if we've reached minimum profit target with no items available
        if (currentProfitTarget <= minProfitTarget && itemsToTry.isEmpty()) {
            Logger.info("Reached minimum profit target (" + minProfitTarget + "gp) with no items available. Stopping script.");
            return true;
        }

        // Check if we've exhausted all items at current profit target
        if (currentItemIndex >= itemsToTry.size() && itemsToTry.size() > 0) {
            Logger.info("Exhausted all items at current profit target: " + currentProfitTarget + "gp. Switching to BUY_LIMIT_EXHAUSTED state.");
            currentState = ScriptState.BUY_LIMIT_EXHAUSTED;
            return false; // Don't stop yet, let the new state handle it
        }

        // Check if all items in database have reached their 4-hour buy limits
        boolean allItemsExhausted = true;
        for (String itemName : getAllItemNames()) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                if (remaining > 0) {
                    allItemsExhausted = false;
                    break;
                }
            }
        }

        if (allItemsExhausted) {
            Logger.info("All items have reached their 4-hour buy limits. Switching to BUY_LIMIT_EXHAUSTED state.");
            currentState = ScriptState.BUY_LIMIT_EXHAUSTED;
            return false; // Don't stop yet, let the new state handle it
        }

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
    
    // Removed: API Price Management Methods - using manual prices only
    

    
    /**
     * Updates which items are eligible for purchase based on buy limits
     */
    private void updatePurchaseEligibility() {
        int eligibleCount = 0;
        
        Logger.info("=== DEBUG: Updating purchase eligibility ===");
        
        for (String itemName : getAllItemNames()) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                boolean eligible = remaining > 0;
                itemEligibleForPurchase.put(itemName, eligible);
                
                Logger.info("Item " + itemName + ": buyLimit=" + itemData.buyLimit + ", remaining=" + remaining + ", eligible=" + eligible);
                
                if (eligible) {
                    eligibleCount++;
                } else {
                    Logger.info("  -> NOT ELIGIBLE: buy limit reached");
                }
            }
        }
        
        Logger.info("Updated purchase eligibility: " + eligibleCount + " items eligible for purchase");
        Logger.info("=== END DEBUG ===");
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
        Logger.info("=== TOP 3 PROFITABLE ITEMS ===");
        Logger.info("Nature rune price: " + natureRuneHighPrice + " gp");
        
        // Create a list of items with profit data
        java.util.List<ProfitItem> profitItems = new ArrayList<>();
        
        for (String itemName : getAllItemNames()) {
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
        Logger.info("TOP 3 MOST PROFITABLE ELIGIBLE ITEMS:");
        int count = 0;
        for (ProfitItem item : profitItems) {
            if (item.eligible && count < 3) {
                Logger.info("- " + item.name + ": " + item.netProfit + " gp net profit (alch: " + item.alchValue + ", avg: " + item.lowPrice + ", nature: " + item.natureCost + ", remaining: " + item.remaining + ")");
                count++;
            }
        }
        
        Logger.info("=== END PROFITABLE ITEMS ANALYSIS ===");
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
            .sorted((e1, e2) -> Integer.compare(e2.getValue().highAlchValue, e1.getValue().highAlchValue))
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
                
                // Use DreamBot's logout method
                if (org.dreambot.api.methods.container.impl.bank.Bank.isOpen()) {
                    org.dreambot.api.methods.container.impl.bank.Bank.close();
                    Sleep.sleep(500, 1000);
                }
                
                // Click logout button
                if (org.dreambot.api.methods.interactive.GameObjects.closest("Logout") != null) {
                    org.dreambot.api.methods.interactive.GameObjects.closest("Logout").interact("Logout");
                    Logger.info("Clicked logout button");
                    Sleep.sleep(2000, 3000);
                } else {
                    Logger.warn("Could not find logout button");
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
     * Cancels all orders, places 3 orders at 700gp profit, then transitions to JUST_ALCH
     */
    private int handleBuyLimitExhaustedState() {
        Logger.info("=== BUY LIMIT EXHAUSTED - CANCELLING ORDERS AND PLACING FINAL ORDERS ===");
        
        // First, cancel all current orders
        if (!GrandExchange.isOpen()) {
            Logger.info("Opening Grand Exchange to cancel orders...");
            GrandExchange.open();
            Sleep.sleep(1000, 2000);
            return 1000;
        }
        
        // Cancel all purchase orders
        if (cancelAllPurchaseOrders()) {
            Logger.info("Successfully cancelled all purchase orders");
        }
        
        // Wait for G.E. interface to update after collection
        Logger.info("Waiting for G.E. interface to update after collection...");
        Sleep.sleep(2000, 3000);
        
        // Place final orders at 700gp profit target
        int finalProfitTarget = 700;
        int ordersPlaced = 0;
        
        // Get top 3 most profitable items (ignore 4-hour text file history in final state)
        List<String> availableItems = new ArrayList<>();
        for (String itemName : getAllItemNames()) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                // In final state, ignore 4-hour purchase history - use full buy limit
                availableItems.add(itemName);
            }
        }
        
        // Sort by alch value (highest first)
        availableItems.sort((a, b) -> Integer.compare(getHighAlchValue(b), getHighAlchValue(a)));
        
        Logger.info("Placing final orders at " + finalProfitTarget + "gp profit target (ignoring 4-hour purchase history)...");
        
        for (String itemName : availableItems) {
            if (ordersPlaced >= 3) break;
            
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int targetBuyPrice = itemData.highAlchValue - finalProfitTarget - natureRuneHighPrice;
                
                if (targetBuyPrice > 0) {
                    Logger.info("Attempting to place final order for " + itemName + " (buy limit: " + itemData.buyLimit + ", target price: " + targetBuyPrice + "gp)");
                    
                    // Use a special method that ignores 4-hour history
                    if (placeFinalBuyOffer(itemName, itemData.buyLimit, targetBuyPrice)) {
                        ordersPlaced++;
                        Sleep.sleep(1000, 2000);
                    }
                }
            }
        }
        
        Logger.info("Placed " + ordersPlaced + " final orders. Transitioning to JUST_ALCH state.");
        
        // Close Grand Exchange and transition to Just Alch state
        GrandExchange.close();
        currentState = ScriptState.JUST_ALCH;
        justAlchMode = true; // Enable just alch mode
        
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
     * Places orders to reach 3 active offers
     */
    private boolean placeOrdersToReachThree() {
        int ordersNeeded = 3 - getActualActiveOffers();
        if (ordersNeeded <= 0) return false;
        
        Logger.info("Have " + getActualActiveOffers() + " active offers, need " + ordersNeeded + " more to reach 3");
        
        List<String> thisRoundOrdered = new ArrayList<>();
        int ordersPlaced = 0;
        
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
                Sleep.sleep(500, 1000);
            } else {
                itemsTriedThisRound++;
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
}