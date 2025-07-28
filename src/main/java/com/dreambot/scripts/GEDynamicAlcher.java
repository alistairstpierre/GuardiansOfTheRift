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

import org.dreambot.api.methods.Calculations;
import org.dreambot.api.methods.container.impl.Inventory;
import org.dreambot.api.methods.interactive.Players;
import org.dreambot.api.methods.world.Worlds;
import org.dreambot.api.script.AbstractScript;
import org.dreambot.api.script.Category;
import org.dreambot.api.script.ScriptManifest;
import org.dreambot.api.utilities.Logger;
import org.dreambot.api.methods.magic.Magic;
import org.dreambot.api.methods.magic.Spell;
import org.dreambot.api.methods.magic.Normal;
import org.dreambot.api.wrappers.items.Item;
import org.dreambot.api.utilities.Sleep;
import javax.swing.*;
import java.awt.*;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.awt.Window;
import org.dreambot.api.input.Mouse;
import java.util.Random;
import org.dreambot.api.methods.skills.Skill;
import org.dreambot.api.methods.skills.Skills;
import java.util.HashMap;
import java.util.Map;
import org.dreambot.api.methods.tabs.Tab;
import org.dreambot.api.methods.tabs.Tabs;
import org.dreambot.api.methods.grandexchange.GrandExchange;
import org.dreambot.api.methods.grandexchange.LivePrices;
import org.dreambot.api.methods.grandexchange.Status;
import org.dreambot.api.methods.grandexchange.GrandExchangeItem;
import org.dreambot.api.methods.widget.Widgets;
import org.dreambot.api.methods.widget.Widget;
import org.dreambot.api.wrappers.widgets.WidgetChild;
import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Set;
import java.util.HashSet;
import java.util.Iterator;
import java.util.ArrayDeque;
import java.util.Deque;
// Note: HttpClient not available in Java 8, using placeholder for now
// import java.net.http.HttpClient;
// import java.net.http.HttpRequest;
// import java.net.http.HttpResponse;
// import java.net.URI;

// Removed: JSON imports - no longer using external APIs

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
    private int alchCount = 0;
    private final Random random = new Random();
    private int startMagicLevel = 0;
    private int startMagicXP = 0;
    private long startTime = 0;
    private int profitPerAlch = 1200; // Placeholder, can be dynamic per item
    private Map<String, Integer> itemPurchasePrices = new HashMap<>(); // item name -> price
    private Map<String, Boolean> itemSkip = new HashMap<>(); // item name -> skip
    private Map<String, Integer> itemAlchCount = new HashMap<>(); // item name -> alched count
    private Map<String, Integer> itemAlchValues = new HashMap<>(); // item name -> alch value (cached)
    
    // Nature rune tracking for accurate cast counting
    private int startNatureRunes = 0; // Track nature runes at script start
    private int lastNatureRuneCount = 0; // Track nature runes from last check
    
    // G.E. Purchase tracking
    private Map<String, PurchaseHistory> itemPurchaseHistory = new HashMap<>(); // item name -> purchase history
    private static final String PURCHASE_HISTORY_DIR = "GEDynamicAlcher";
    private static final String PURCHASE_HISTORY_FILE = "purchase_history.txt";
    private static final long FOUR_HOURS_MS = 4 * 60 * 60 * 1000; // 4 hours in milliseconds
    
    // Purchase tracking improvements
    private long lastPurchaseHistorySave = 0;
    private static final long PURCHASE_HISTORY_SAVE_INTERVAL = 5 * 60 * 1000; // Save every 5 minutes
    private Map<String, PendingOffer> pendingOffers = new HashMap<>(); // Track pending offers
    private Map<String, Integer> inventoryBeforeCollection = new HashMap<>(); // Track inventory before collecting items
    private long lastPendingOfferCleanup = 0;
    private static final long PENDING_OFFER_CLEANUP_INTERVAL = 10 * 60 * 1000; // Cleanup every 10 minutes
    
    // Removed: API Price tracking - using manual prices only
    private Map<String, Boolean> itemEligibleForPurchase = new HashMap<>(); // item name -> can buy (not at buy limit)
    
    // Nature rune cost tracking
    private int natureRuneHighPrice = 101; // Default high price for nature runes (will be updated from LivePrices)
    private static final int NATURE_RUNE_ID = 561; // Item ID for nature runes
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
        NATURE_RUNE_RESTOCK // Restocking nature runes
    }
    private ScriptState currentState = ScriptState.SETUP;
    private boolean inBuyingMode = false; // Track if we're actively in buying mode
    private int ordersToPlace = 3; // Number of orders to place in buying state
    private int failedPurchaseAttempts = 0; // Track failed purchase attempts to prevent infinite loops
    
    // Profit-based item selection system
    private int currentProfitTarget = 500; // Start with 500gp profit target
    private int minProfitTarget = 200; // Minimum profit target before stopping
    private int profitDecrement = 100; // Reduce profit target by 100gp each cycle
    private List<String> itemsToTry = new ArrayList<>(); // Items to try at current profit target
    private int currentItemIndex = 0; // Current item index in the list
    private int itemsTriedThisRound = 0; // Track how many items we've tried in current round
    private long lastOrderTime = 0; // Track when we last placed orders
    private long lastAlchTime = 0; // Track when we last alched
    private long lastGECheckTime = 0; // Track when we last checked G.E. for items
    private static final long ORDER_WAIT_TIME = 20 * 1000; // 20 seconds wait after orders (reduced from 60)
    private static final long NO_ITEMS_WAIT_TIME = 10 * 1000; // 10 seconds wait when no items (reduced from 15)
    private static final long GECheck_INTERVAL = 3 * 60 * 1000; // 3 minutes between G.E. checks
    private static final int MIN_BUYING_ROUNDS = 3; // Minimum rounds before cancelling orders that have started buying
    
    // Add at the top with other fields:
    private final Deque<String> lastOrderedItems = new ArrayDeque<>(); // Tracks last 3 ordered items
    private Map<String, Integer> itemBuyingRounds = new HashMap<>(); // Track how many rounds each item has been buying
    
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

    // New inventory tracking system for accurate cast counting
    private static class InventoryItem {
        public final String name;
        public int baselineQuantity; // The quantity we started with (after purchase)
        public int currentQuantity; // Current quantity in inventory
        public final int purchasePrice;
        public final int alchValue;
        
        public InventoryItem(String name, int quantity, int purchasePrice, int alchValue) {
            this.name = name;
            this.baselineQuantity = quantity;
            this.currentQuantity = quantity;
            this.purchasePrice = purchasePrice;
            this.alchValue = alchValue;
        }
        
        /**
         * Gets the number of items consumed since baseline
         */
        public int getConsumedCount() {
            return baselineQuantity - currentQuantity;
        }
        
        /**
         * Updates the current quantity and returns how many were consumed
         */
        public int updateQuantity(int newQuantity) {
            int consumed = currentQuantity - newQuantity;
            if (consumed > 0) {
                currentQuantity = newQuantity;
                return consumed;
            }
            currentQuantity = newQuantity;
            return 0;
        }
    }
    
    private List<InventoryItem> inventoryTracking = new ArrayList<>();
    private int totalCasts = 0; // Total casts based on inventory tracking
    private long lastInventoryUpdate = 0; // Track when we last updated inventory

    @Override
    public void onStart() {
        Logger.info("GEDynamicAlcher started!");
        startMagicLevel = Skills.getRealLevel(Skill.MAGIC);
        startMagicXP = Skills.getExperience(Skill.MAGIC);
        startTime = System.currentTimeMillis();
        
        // Initialize nature rune tracking
        startNatureRunes = Inventory.count("Nature rune");
        lastNatureRuneCount = startNatureRunes;
        Logger.info("Starting with " + startNatureRunes + " nature runes");
        
        // Initialize inventory tracking system
        initializeInventoryTracking();
        
        // Update nature rune price from DreamBot's LivePrices
        updateNatureRunePrice();
        
        showCombinedWarningAndPriceDialog();
        // Only run further setup if not in Just Alch mode
        if (justAlchMode) {
            Logger.info("Just Alch mode: skipping G.E. and price setup, going straight to alching.");
            currentState = ScriptState.ALCHING;
            started = true;
            return;
        }
        // Full setup for G.E. Dynamic Alch mode
        loadPurchaseHistory();
        printProfitableItems();
        updatePurchaseEligibility();
        initializeProfitBasedSystem();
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
                alchCount = 0; // Reset total alch count for new session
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
            return 500;
        }
        // In Just Alch mode, only run alching logic
        if (justAlchMode) {
            return handleAlchingState();
        }
        // Check if we should save purchase history (every 5 minutes)
        if (shouldSavePurchaseHistory()) {
            Logger.info("Saving purchase history to file...");
            savePurchaseHistory();
        }
        // Clean up old pending offers (every 10 minutes)
        if (shouldCleanupPendingOffers()) {
            Logger.info("Cleaning up old pending offers...");
            cleanupOldPendingOffers();
        }
        // Periodically refresh inventory tracking to catch any missed items (every 30 seconds)
        if (System.currentTimeMillis() - lastInventoryUpdate > 30000) {
            Logger.info("Periodic inventory tracking refresh...");
            detectCastsRobust();
        }
        // Handle different script states
        switch (currentState) {
            case SETUP:
                // Still in setup, wait for user input
                return 500;
            case CHECK_EXISTING_ORDERS:
                // Check and cancel existing G.E. orders
                return handleCheckExistingOrdersState();
            case ALCHING:
                // Check if we need to buy items or if we should stop
                if (shouldStopScript()) {
                    Logger.info("Stopping script - all items exhausted or minimum profit reached.");
                    return stopScript();
                }
                if (shouldCheckGEForItems()) {
                    currentState = ScriptState.CHECK_EXISTING_ORDERS;
                    Logger.info("Transitioning to CHECK_EXISTING_ORDERS state - need to restock items");
                    return 100;
                }
                // Normal alching logic
                return handleAlchingState();
            case GE_BUYING:
                // Handle G.E. buying
                return handleGEBuyingState();
            case NATURE_RUNE_RESTOCK:
                // Handle nature rune restocking
                return handleNatureRuneRestockState();
        }
        return 500;
    }
    
    private int handleAlchingState() {
        // Removed: Anti-ban AFK logic
        // Check if we have any alchable items
        List<Item> alchableItems = Inventory.all(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        if (alchableItems.isEmpty()) {
            if (justAlchMode) {
                Logger.info("No alchable items found in inventory. Just Alch mode: idling.");
                return 5000; // Idle, do nothing
            } else {
                Logger.info("No alchable items found in inventory. Checking existing G.E. orders.");
                currentState = ScriptState.CHECK_EXISTING_ORDERS;
                return 1000;
            }
        }
        // Alch all items except coins/nature runes
        if (alchInventory()) {
            // TODO: Add logic for next state (e.g., GE restock)
        }
        // Anti-ban: Less frequent mouse movement (30% chance instead of 70%)
        if (random.nextDouble() < 0.3) {
            moveMouseSlightly();
        }
        // Optimized: Faster alching loop (1200–1600ms)
        return 1200 + random.nextInt(400);
    }
    
    private int handleCheckExistingOrdersState() {
        // Open Grand Exchange if not already open
        if (!GrandExchange.isOpen()) {
            if (!GrandExchange.open()) {
                return 2000;
            }
            Sleep.sleep(1000, 2000);
        }
        
        // Collect any completed items first
        if (collectCompletedItems()) {
            return 1000;
        }
        
        // Cancel all existing purchase orders
        if (cancelAllPurchaseOrders()) {
            return 1000;
        }
        
        // All orders cancelled, transition to buying state
        Logger.info("All existing orders cancelled. Transitioning to buying state to place " + ordersToPlace + " new orders.");
        currentState = ScriptState.GE_BUYING;
        inBuyingMode = true;
        return 1000;
    }
    
    private int handleNatureRuneRestockState() {
        Logger.info("Handling nature rune restock state...");
        
        // Check if we have any completed nature rune orders to collect
        if (GrandExchange.isOpen() && GrandExchange.isReadyToCollect()) {
            Logger.info("Collecting completed nature rune orders...");
            GrandExchange.collect();
            Sleep.sleep(500, 1000);
            return 1000; // Check again immediately after collection
        }
        
        // Check if we still need nature runes
        int currentNatureRunes = Inventory.count("Nature rune");
        if (currentNatureRunes > 0) {
            Logger.info("Nature runes available (" + currentNatureRunes + "), returning to alching state");
            if (GrandExchange.isOpen()) {
                GrandExchange.close();
            }
            currentState = ScriptState.ALCHING;
            return 1000;
        }
        
        // Check cooldown
        long timeSinceLastRestockAttempt = System.currentTimeMillis() - lastNatureRuneRestockAttempt;
        if (timeSinceLastRestockAttempt < NATURE_RUNE_RESTOCK_COOLDOWN) {
            Logger.info("Nature rune restock cooldown active (" + ((NATURE_RUNE_RESTOCK_COOLDOWN - timeSinceLastRestockAttempt)/1000) + "s remaining)");
            return 5000; // Wait 5 seconds before checking again
        }
        
        // Open Grand Exchange if not already open
        if (!GrandExchange.isOpen()) {
            if (!GrandExchange.open()) {
                Logger.warn("Failed to open Grand Exchange for nature rune restock");
                return 2000;
            }
            Sleep.sleep(1000, 2000);
        }
        
        // Attempt to restock nature runes
        Logger.info("Attempting to restock nature runes...");
        lastNatureRuneRestockAttempt = System.currentTimeMillis();
        
        if (restockNatureRunes()) {
            Logger.info("Successfully placed nature rune order, waiting for collection...");
            // Don't close G.E. immediately - wait for nature runes to be collected
            // The next iteration will check if nature runes are available and close G.E. then
            return 2000; // Check again in 2 seconds
        } else {
            Logger.warn("Failed to restock nature runes, will retry after cooldown");
            // Don't close G.E. immediately - let it stay open for a bit to collect any items
            // The next iteration will handle the cooldown and G.E. management
            return 5000; // Wait 5 seconds before next attempt
        }
    }
    
    private int handleGEBuyingState() {
        // Open Grand Exchange if not already open
        if (!GrandExchange.isOpen()) {
            if (!GrandExchange.open()) {
                return 2000;
            }
            Sleep.sleep(1000, 2000);
        }
        
        // Collect any completed items first
        if (collectCompletedItems()) {
            return 1000;
        }
        
        // Count current active offers
        GrandExchangeItem[] items = GrandExchange.getItems();
        int activeOffers = 0;
        Set<String> itemsInSlots = new HashSet<>();
        
        for (int slot = 0; slot < items.length; slot++) {
            GrandExchangeItem item = items[slot];
            if (item != null && item.getName() != null && !item.getName().isEmpty() && !item.getName().equals("null")) {
                activeOffers++;
                itemsInSlots.add(item.getName());
            }
        }
        
        // If we have 3 active offers, wait and then check for items to alch
        if (activeOffers >= 3) {
            long timeSinceLastOrder = System.currentTimeMillis() - lastOrderTime;
            
            // Check if we have items to alch
            List<Item> alchableItems = Inventory.all(item -> 
                item != null && 
                !item.getName().equalsIgnoreCase("Coins") && 
                !item.getName().equalsIgnoreCase("Nature rune")
            );
            
            if (!alchableItems.isEmpty()) {
                // We have items to alch, return to alching state
                Logger.info("Have " + alchableItems.size() + " alchable items, returning to alching state.");
                GrandExchange.close();
                currentState = ScriptState.ALCHING;
                inBuyingMode = false;
                lastGECheckTime = System.currentTimeMillis();
                return 1000;
            } else if (timeSinceLastOrder >= ORDER_WAIT_TIME) {
                // No items and we've waited long enough, cancel orders and try next items
                Logger.info("No items to alch after " + (ORDER_WAIT_TIME/1000) + " seconds, cancelling orders and trying next items.");
                cancelAllPurchaseOrders();
                currentState = ScriptState.CHECK_EXISTING_ORDERS;
                return 1000;
            } else {
                // Still waiting for items to buy
                Logger.info("Waiting for items to buy... (" + ((ORDER_WAIT_TIME - timeSinceLastOrder)/1000) + "s remaining)");
                return 5000;
            }
        }
        
        // We have fewer than 3 active offers, place more orders
        int ordersNeeded = 3 - activeOffers;
        Logger.info("Have " + activeOffers + " active offers, need " + ordersNeeded + " more to reach 3");
        
        // Place the needed number of orders
        List<String> thisRoundOrdered = new ArrayList<>();
        for (int i = 0; i < ordersNeeded; i++) {
            String nextItem = getNextItemToTry();
            if (nextItem != null) {
                Logger.info("Attempting to place order for " + nextItem + " (attempt " + (i + 1) + "/" + ordersNeeded + ", items tried: " + itemsTriedThisRound + ")");
                if (placeBuyOfferWithProfitTarget(nextItem)) {
                    itemsInSlots.add(nextItem);
                    thisRoundOrdered.add(nextItem);
                    activeOffers++;
                    itemsTriedThisRound++; // Only increment when order is successfully placed
                    Sleep.sleep(1000, 2000); // Wait between offers
                } else {
                    Logger.warn("Failed to place buy offer for " + nextItem + " - will try next item");
                }
            } else {
                // No more items to try at current profit target
                Logger.info("No more items to try at " + currentProfitTarget + "gp profit target");
                if (currentProfitTarget > minProfitTarget) {
                    reduceProfitTarget();
                    // Try again with new profit target
                    String newItem = getNextItemToTry();
                    if (newItem != null) {
                        Logger.info("Trying " + newItem + " with reduced profit target " + currentProfitTarget + "gp");
                        if (placeBuyOfferWithProfitTarget(newItem)) {
                            itemsInSlots.add(newItem);
                            thisRoundOrdered.add(newItem);
                            activeOffers++;
                            itemsTriedThisRound++; // Only increment when order is successfully placed
                        }
                    } else {
                        Logger.warn("No items available even with reduced profit target");
                    }
                } else {
                    Logger.warn("Reached minimum profit target with no items available");
                    break;
                }
            }
        }
        
        // Update lastOrderedItems with this round's orders
        for (String item : thisRoundOrdered) {
            lastOrderedItems.addLast(item);
            if (lastOrderedItems.size() > 3) lastOrderedItems.removeFirst();
        }
        
        // If we successfully placed any offers, record the time
        if (!thisRoundOrdered.isEmpty()) {
            lastOrderTime = System.currentTimeMillis();
            Logger.info("Placed " + thisRoundOrdered.size() + " orders, waiting for items to buy...");
        }
        
        return 2000; // Wait a bit after placing offers
    }
    
    /**
     * Collects completed items from G.E. slots and updates purchase history
     */
    private boolean collectCompletedItems() {
        // Check if any slot is ready to collect
        if (GrandExchange.isReadyToCollect()) {
            // Record inventory before collection
            recordInventoryBeforeCollection();
            
            if (GrandExchange.collect()) {
                Sleep.sleep(500, 1000);
                
                // Check for completed offers and update purchase history based on inventory changes
                checkForCompletedOffers();
                
                // Update inventory tracking when new items are received
                updateInventoryTracking();
                
                return true; // Successfully collected
            }
        }
        return false; // No items to collect
    }
    
    /**
     * Records current inventory quantities before collecting items
     */
    private void recordInventoryBeforeCollection() {
        inventoryBeforeCollection.clear();
        
        // Record quantities of all tracked items in inventory
        for (String itemName : getAllItemNames()) {
            int quantity = Inventory.count(itemName);
            if (quantity > 0) {
                inventoryBeforeCollection.put(itemName, quantity);
                Logger.info("Pre-collection inventory: " + itemName + " = " + quantity);
            }
        }
    }
    
    /**
     * Checks for completed offers and updates purchase history based on inventory changes
     */
    private void checkForCompletedOffers() {
        Logger.info("Checking for completed offers based on inventory changes");
        // Log inventory before and after
        Logger.info("Inventory before collection: " + inventoryBeforeCollection);
        Map<String, Integer> inventoryAfterCollection = new HashMap<>();
        for (String itemName : getAllItemNames()) {
            int currentQuantity = Inventory.count(itemName);
            inventoryAfterCollection.put(itemName, currentQuantity);
        }
        Logger.info("Inventory after collection: " + inventoryAfterCollection);
        Logger.info("Pending offers at collection: " + pendingOffers);
        
        // Track all completed offers to handle multiple simultaneous completions
        List<String> completedOfferKeys = new ArrayList<>();
        
        // Check each tracked item for inventory changes
        for (String itemName : getAllItemNames()) {
            int currentQuantity = inventoryAfterCollection.getOrDefault(itemName, 0);
            int previousQuantity = inventoryBeforeCollection.getOrDefault(itemName, 0);
            if (currentQuantity > previousQuantity) {
                int quantityReceived = currentQuantity - previousQuantity;
                Logger.info("Detected inventory change: " + itemName + " +" + quantityReceived + " (was " + previousQuantity + ", now " + currentQuantity + ")");
                
                // Find all matching pending offers for this item (in case multiple orders completed)
                List<Map.Entry<String, PendingOffer>> matchingOffers = new ArrayList<>();
                for (Map.Entry<String, PendingOffer> entry : pendingOffers.entrySet()) {
                    PendingOffer offer = entry.getValue();
                    if (offer.itemName.equals(itemName)) {
                        matchingOffers.add(entry);
                    }
                }
                
                if (!matchingOffers.isEmpty()) {
                    // Sort by timestamp to process oldest first
                    matchingOffers.sort((a, b) -> Long.compare(a.getValue().timestamp, b.getValue().timestamp));
                    
                    int remainingToProcess = quantityReceived;
                    for (Map.Entry<String, PendingOffer> entry : matchingOffers) {
                        if (remainingToProcess <= 0) break;
                        
                        String completedOfferKey = entry.getKey();
                        PendingOffer matchingOffer = entry.getValue();
                        
                        // Calculate how much of this offer was completed
                        int offerQuantity = Math.min(remainingToProcess, matchingOffer.quantity);
                        
                        // Record the purchase
                        recordPurchase(itemName, offerQuantity, matchingOffer.pricePerItem);
                        
                        // Update baseline for accurate cast tracking
                        updateBaselineAfterPurchase(itemName, offerQuantity);
                        
                        // Update remaining quantity to process
                        remainingToProcess -= offerQuantity;
                        
                        // Check if this was a partial completion
                        if (offerQuantity < matchingOffer.quantity) {
                            // Partial completion - update the pending offer with remaining quantity
                            int remainingQuantity = matchingOffer.quantity - offerQuantity;
                            matchingOffer.quantity = remainingQuantity;
                            Logger.info("Partial completion: " + offerQuantity + "x " + itemName + " received, " + remainingQuantity + " still pending");
                        } else {
                            // Full completion - mark for removal
                            completedOfferKeys.add(completedOfferKey);
                            Logger.info("Full completion: " + offerQuantity + "x " + itemName + " received (offered: " + matchingOffer.quantity + ")");
                        }
                        Logger.info("Recorded completed purchase: " + offerQuantity + "x " + itemName + " at " + matchingOffer.pricePerItem + " gp each");
                    }
                    
                    // Remove completed offers
                    for (String key : completedOfferKeys) {
                        pendingOffers.remove(key);
                    }
                } else {
                    // No matching pending offer found, but we received items
                    Logger.warn("Received " + quantityReceived + "x " + itemName + " but no matching pending offer found");
                }
            } else {
                Logger.info("No inventory change for: " + itemName + " (before: " + previousQuantity + ", after: " + currentQuantity + ")");
            }
        }
        // Clear the inventory tracking
        inventoryBeforeCollection.clear();
    }
    
    /**
     * Cancels all existing purchase orders
     */
    private boolean cancelAllPurchaseOrders() {
        GrandExchangeItem[] items = GrandExchange.getItems();
        boolean cancelledAny = false;
        
        for (int slot = 0; slot < items.length; slot++) {
            GrandExchangeItem item = items[slot];
            if (item != null && item.getName() != null && !item.getName().isEmpty() && !item.getName().equals("null")) {
                String itemName = item.getName();
                int buyingRounds = itemBuyingRounds.getOrDefault(itemName, 0);
                
                // Check if this item has started buying by looking at the status
                boolean hasStartedBuying = item.getStatus() != Status.EMPTY;
                
                Logger.info("Checking slot " + slot + ": " + itemName + " (status: " + item.getStatus() + ", rounds: " + buyingRounds + "/" + MIN_BUYING_ROUNDS + ", hasStartedBuying: " + hasStartedBuying + ")");
                
                if (hasStartedBuying && buyingRounds < MIN_BUYING_ROUNDS) {
                    // Item has started buying but hasn't been given enough rounds yet
                    Logger.info("Keeping " + itemName + " in slot " + slot + " (status: " + item.getStatus() + ", rounds: " + buyingRounds + "/" + MIN_BUYING_ROUNDS + ")");
                    // Increment the buying rounds counter
                    itemBuyingRounds.put(itemName, buyingRounds + 1);
                } else {
                    // Cancel the order - either it hasn't started buying or has had enough rounds
                    Logger.info("Cancelling offer for " + itemName + " in slot " + slot + " (status: " + item.getStatus() + ", rounds: " + buyingRounds + "/" + MIN_BUYING_ROUNDS + ")");
                    if (GrandExchange.cancelOffer(slot)) {
                        Sleep.sleep(500, 1000);
                        cancelledAny = true;
                        // Reset buying rounds for this item
                        itemBuyingRounds.remove(itemName);
                    }
                }
            }
        }
        
        if (cancelledAny) {
            Logger.info("Cancelled some purchase orders. Collecting any completed items.");
            // Collect any items that were completed before cancellation
            if (GrandExchange.isReadyToCollect()) {
                GrandExchange.collect();
                Sleep.sleep(500, 1000);
            }
        } else {
            Logger.info("No orders cancelled (all items still buying or have had enough rounds).");
        }
        
        return cancelledAny;
    }
    
    // Removed: fillEmptyBuySlots method - using profit-based system instead
    
    // Removed: findBestItemForSlot method - using profit-based system instead
    
    /**
     * Gets the total number of items in inventory (excluding coins and nature runes)
     */
    private int getTotalInventoryItems() {
        return Inventory.count(item -> item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune"));
    }
    
    /**
     * Places a buy offer for an item based on profit target
     */
    private boolean placeBuyOfferWithProfitTarget(String itemName) {
        ItemData itemData = getItemData(itemName);
        if (itemData != null) {
            int buyLimit = itemData.buyLimit;
            int remaining = getRemainingBuyLimit(itemName, buyLimit);
            
            Logger.info("Buy limit check for " + itemName + ": buy limit=" + buyLimit + ", remaining=" + remaining);
            
            if (remaining > 0) {
                // Calculate the price we need to pay to get our target profit
                int targetBuyPrice = itemData.highAlchValue - currentProfitTarget - natureRuneHighPrice;
                
                if (targetBuyPrice <= 0) {
                    Logger.warn("Cannot achieve " + currentProfitTarget + "gp profit for " + itemName + " (target price would be " + targetBuyPrice + "gp)");
                    return false;
                }
                
                // Buy the remaining quantity (already accounts for previous purchases from text file)
                int quantityToBuy = remaining;
                
                Logger.info("Placing offer for " + itemName + ": " + quantityToBuy + " @ " + targetBuyPrice + "gp each (alch value: " + itemData.highAlchValue + ", target profit: " + currentProfitTarget + "gp, nature cost: " + natureRuneHighPrice + "gp)");
                
                // Use the direct buyItem method
                if (GrandExchange.buyItem(itemName, quantityToBuy, targetBuyPrice)) {
                    // Track this as a pending offer
                    String offerKey = itemName + "_" + System.currentTimeMillis();
                    pendingOffers.put(offerKey, new PendingOffer(itemName, quantityToBuy, targetBuyPrice, -1));
                    Logger.info("Successfully placed buy offer for " + itemName + " (pending completion)");
                    
                    // Add this item to the end of the items to try list for future attempts
                    if (!itemsToTry.contains(itemName)) {
                        itemsToTry.add(itemName);
                        Logger.info("Added " + itemName + " to items to try list for future attempts");
                    }
                    
                    return true;
                } else {
                    Logger.warn("Failed to place buy offer for " + itemName);
                }
            } else {
                Logger.info("Cannot buy " + itemName + " - buy limit reached");
            }
        } else {
            Logger.warn("Item data not found for " + itemName);
        }
        
        return false;
    }
    
    /**
     * Places a buy offer for an item in the specified slot (legacy method)
     */
    private boolean placeBuyOffer(int slot, String itemName) {
        return placeBuyOfferWithProfitTarget(itemName);
    }

    @Override
    public void onPaint(Graphics2D g) {
        long runtime = System.currentTimeMillis() - startTime;
        double hours = runtime / 3600000.0;
        int currentLevel = Skills.getRealLevel(Skill.MAGIC);
        int currentXP = Skills.getExperience(Skill.MAGIC);
        int xpGained = currentXP - startMagicXP;
        int levelsGained = currentLevel - startMagicLevel;
        
        // Use the new inventory tracking system for accurate cast counting and profit calculation
        int totalCasts = this.totalCasts; // Use the tracked total casts
        int totalProfit = calculateTotalProfit(); // Use the new profit calculation method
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

    private void moveMouseSlightly() {
        // Move mouse by a small random offset, or to a random UI area occasionally
        if (random.nextDouble() < 0.9) {
            Point pos = Mouse.getPosition();
            if (pos != null) {
                int dx = random.nextInt(7) - 3; // -3 to +3 px
                int dy = random.nextInt(7) - 3;
                Mouse.move(new Point(pos.x + dx, pos.y + dy));
            }
        } else {
            // Occasionally move mouse to a random UI area (e.g., minimap, stats tab)
            int x = 550 + random.nextInt(150); // Example minimap area
            int y = 50 + random.nextInt(60);
            Mouse.move(new Point(x, y));
        }
    }

    /**
     * Alchs all items in inventory except coins/nature runes/noted, always starting with the lowest stack.
     * Moves each item to slot 13 before alching for consistency.
     * Tracks actual nature rune consumption instead of clicks for accurate cast counting.
     * @return true if no more alchable items remain, false otherwise
     */
    private boolean alchInventory() {
        List<Item> items = Inventory.all(item -> item != null && !item.getName().equalsIgnoreCase("Coins") && !item.getName().equalsIgnoreCase("Nature rune"))
            .stream().collect(Collectors.toList());
        
        Logger.info("=== Item Selection Debug ===");
        Logger.info("Found " + items.size() + " alchable items in inventory:");
        for (Item item : items) {
            Logger.info("  - " + item.getName() + " (amount: " + item.getAmount() + ", slot: " + item.getSlot() + ")");
        }
        
        if (items.isEmpty()) {
            Logger.info("No alchable items found.");
            return true;
        }
        
        // Find the item with the lowest stack, and if tied, pick the one with the lowest slot number
        Item lowestStack = items.stream()
            .min(Comparator.comparingInt(Item::getAmount)
                .thenComparingInt(Item::getSlot))
            .orElse(null);
            
        if (lowestStack == null) {
            Logger.info("No lowest stack item found.");
            return true;
        }
        
        Logger.info("Selected item: " + lowestStack.getName() + " (amount: " + lowestStack.getAmount() + ", slot: " + lowestStack.getSlot() + ")");
        
        // Move the lowest stack item to slot 13 if not already there
        if (lowestStack.getSlot() != 12) {
            Logger.info("Moving " + lowestStack.getName() + " from slot " + lowestStack.getSlot() + " to slot 12");
            Inventory.swap(lowestStack.getSlot(), 12);
            Sleep.sleep(600 + random.nextInt(400)); // Optimized: 0.6–1.0s
            Logger.info("Swap completed, continuing to alch");
            // Don't return false - continue to alch the item that's now in slot 12
        } else {
            Logger.info("Item " + lowestStack.getName() + " already in slot 12, proceeding to alch");
        }
        
        // Cast high alchemy on the item in slot 13
        Item toAlch = Inventory.getItemInSlot(12);
        Logger.info("Item in slot 12: " + (toAlch != null ? toAlch.getName() + " (amount: " + toAlch.getAmount() + ")" : "null"));
        
        if (toAlch == null) {
            Logger.info("No item found in slot 12, returning false");
            return false;
        }
        if (toAlch.getName().equalsIgnoreCase("Coins") || toAlch.getName().equalsIgnoreCase("Nature rune")) {
            Logger.info("Item in slot 12 is coins or nature rune, skipping");
            return false;
        }
        
        // Check if we can cast high alchemy
        if (!Magic.canCast(Normal.HIGH_LEVEL_ALCHEMY)) {
            Logger.warn("Cannot cast High Alchemy (missing runes or requirements).");
            
            // Check if we're out of nature runes
            int currentNatureRunes = Inventory.count("Nature rune");
            if (currentNatureRunes <= 0) {
                Logger.info("Out of nature runes! Transitioning to nature rune restock state.");
                currentState = ScriptState.NATURE_RUNE_RESTOCK;
                return true; // Stop alching and let the new state handle restocking
            } else {
                Logger.warn("Cannot cast High Alchemy despite having " + currentNatureRunes + " nature runes. Stopping alching.");
                return true; // Stop alching
            }
        }
        
        Logger.info("Attempting to cast High Alchemy on '" + toAlch.getName() + "'.");
        
        // Cast the spell first
        if (Magic.castSpell(Normal.HIGH_LEVEL_ALCHEMY)) {
            Logger.info("High Alchemy spell cast, waiting for selection...");
            
            // Wait longer for spell to be selected
            if (Sleep.sleepUntil(() -> Magic.isSpellSelected(), 3000)) {
                Logger.info("Spell selected successfully. Clicking on item...");
                
                // Try different interaction methods
                boolean clicked = false;
                
                // Method 1: Use "Cast" interaction
                if (toAlch.interact("Cast")) {
                    clicked = true;
                    Logger.info("Used 'Cast' interaction.");
                }
                // Method 2: Use "Use" interaction if Cast fails
                else if (toAlch.interact("Use")) {
                    clicked = true;
                    Logger.info("Used 'Use' interaction.");
                }
                // Method 3: Use left-click if both fail
                else if (toAlch.interact()) {
                    clicked = true;
                    Logger.info("Used default interaction.");
                }
                
                if (clicked) {
                    // Wait longer for the spell to complete
                    Sleep.sleep(600 + random.nextInt(400)); // 600-1000ms
                    
                    // Wait a bit more for the spell to actually consume the item
                    Sleep.sleep(200 + random.nextInt(300)); // Additional 200-500ms
                    
                    // Update inventory tracking to detect consumed items
                    updateInventoryTracking();
                    
                    // Also run robust detection as a backup
                    detectCastsRobust();
                } else {
                    Logger.info("Failed to interact with item for alching.");
                }
            } else {
                Logger.info("Spell selection timed out.");
            }
        } else {
            Logger.info("Failed to cast High Alchemy spell.");
        }
        
        return false;
    }

    @Override
    public void onExit() {
        Logger.info("Saving purchase history to file...");
        savePurchaseHistory();
        Logger.info("GEDynamicAlcher stopped!");
    }
    
    /**
     * Loads purchase history from JSON file
     */
    private void loadPurchaseHistory() {
        try {
            // Create directory if it doesn't exist
            Path dirPath = Paths.get(PURCHASE_HISTORY_DIR);
            if (!Files.exists(dirPath)) {
                Files.createDirectories(dirPath);
                Logger.info("Created purchase history directory: " + PURCHASE_HISTORY_DIR);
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
            Path dirPath = Paths.get(PURCHASE_HISTORY_DIR);
            if (!Files.exists(dirPath)) {
                Files.createDirectories(dirPath);
            }
            
            Path filePath = dirPath.resolve(PURCHASE_HISTORY_FILE);
            StringBuilder sb = new StringBuilder();
            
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
        Logger.info("Purchase history for " + itemName + ": " + (history != null ? "found" : "not found") + ", average price: " + averagePrice + "gp");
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
        updateItemsToTry(false); // Default behavior - reset index
    }
    
    /**
     * Updates the list of items to try at the current profit target
     * @param preserveIndex If true, don't reset currentItemIndex (for buy limit updates)
     */
    private void updateItemsToTry(boolean preserveIndex) {
        itemsToTry.clear();
        if (!preserveIndex) {
            currentItemIndex = 0;
        }
        // Don't reset itemsTriedThisRound here - only reset it when changing profit targets
        
        // Create a list of items with profit data for sorting
        List<ProfitItem> profitItems = new ArrayList<>();
        
        for (String itemName : getAllItemNames()) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int alchValue = itemData.highAlchValue;
                int buyLimit = itemData.buyLimit;
                int remaining = getRemainingBuyLimit(itemName, buyLimit);
                
                // Check if we can buy this item and if it meets our profit target
                if (remaining > 0) {
                    // Calculate what price we'd need to pay to get our target profit
                    int targetBuyPrice = alchValue - currentProfitTarget - natureRuneHighPrice;
                    
                    Logger.info("Profit check for " + itemName + ": alch=" + alchValue + ", target profit=" + currentProfitTarget + ", nature cost=" + natureRuneHighPrice + ", target buy price=" + targetBuyPrice + ", remaining=" + remaining);
                    
                    if (targetBuyPrice > 0) {
                        profitItems.add(new ProfitItem(itemName, alchValue, targetBuyPrice, natureRuneHighPrice, currentProfitTarget, buyLimit, 0, remaining, true));
                    } else {
                        Logger.info("Skipping " + itemName + " - cannot achieve " + currentProfitTarget + "gp profit (target price would be " + targetBuyPrice + "gp)");
                    }
                } else {
                    Logger.info("Skipping " + itemName + " - no remaining buy limit (buy limit=" + buyLimit + ", remaining=" + remaining + ")");
                }
            }
        }
        
        // Sort by profit potential (highest alch value first, then by remaining quantity)
        profitItems.sort((a, b) -> {
            // First sort by alch value (highest first)
            int alchCompare = Integer.compare(b.alchValue, a.alchValue);
            if (alchCompare != 0) return alchCompare;
            // Then by remaining quantity (highest first)
            return Integer.compare(b.remaining, a.remaining);
        });
        
        // Add sorted items to the list
        for (ProfitItem item : profitItems) {
            itemsToTry.add(item.name);
            Logger.info("Added " + item.name + " to try list (alch: " + item.alchValue + "gp, target price: " + item.lowPrice + "gp for " + currentProfitTarget + "gp profit, remaining: " + item.remaining + ")");
        }
        
        Logger.info("Updated items to try: " + itemsToTry.size() + " items at " + currentProfitTarget + "gp profit target (sorted by profit potential)");
    }
    
    /**
     * Gets the next item to try buying
     */
    private String getNextItemToTry() {
        if (currentItemIndex >= itemsToTry.size()) {
            // We've tried all items at this profit target
            return null;
        }
        
        String itemName = itemsToTry.get(currentItemIndex);
        currentItemIndex++;
        return itemName;
    }
    
    /**
     * Reduces profit target and resets item list
     */
    private void reduceProfitTarget() {
        currentProfitTarget -= profitDecrement;
        if (currentProfitTarget < minProfitTarget) {
            currentProfitTarget = minProfitTarget;
        }
        
        Logger.info("Reduced profit target to: " + currentProfitTarget + "gp");
        itemsTriedThisRound = 0; // Reset items tried counter for new profit target
        currentItemIndex = 0; // Reset item index for new profit target
        updateItemsToTry(false); // Reset index for new profit target
    }
    
    /**
     * Checks if we should stop the script (all items exhausted or minimum profit reached)
     */
    private boolean shouldStopScript() {
        // Check if we've reached minimum profit target and no items available
        if (currentProfitTarget <= minProfitTarget && itemsToTry.isEmpty()) {
            Logger.info("Reached minimum profit target (" + minProfitTarget + "gp) with no items available. Stopping script.");
            return true;
        }
        
        // Check if all items in database have reached their 4-hour buy limits
        boolean allItemsExhausted = true;
        for (String itemName : getAllItemNames()) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int buyLimit = itemData.buyLimit;
                int purchased = getTotalPurchased(itemName);
                if (purchased < buyLimit) {
                    allItemsExhausted = false;
                    break;
                }
            }
        }
        
        if (allItemsExhausted) {
            Logger.info("All items have reached their 4-hour buy limits. Stopping script.");
            return true;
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
        // Logout
        if (Players.getLocal() != null) {
            // You can add logout logic here if needed
            Logger.info("Script stopped successfully.");
        }
        return -1; // Stop the script
    }
    
    // Removed: API Price Management Methods - using manual prices only
    

    
    /**
     * Updates which items are eligible for purchase based on buy limits
     */
    private void updatePurchaseEligibility() {
        itemEligibleForPurchase.clear();
        
        for (String itemName : getAllItemNames()) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                boolean canBuy = canBuyMore(itemName, itemData.buyLimit);
                itemEligibleForPurchase.put(itemName, canBuy);
                
                if (!canBuy) {
                    Logger.info("Item " + itemName + " not eligible for purchase (buy limit reached)");
                }
            }
        }
        
        int eligibleCount = (int) itemEligibleForPurchase.values().stream().filter(b -> b).count();
        Logger.info("Updated purchase eligibility: " + eligibleCount + " items eligible for purchase");
    }
    
    /**
     * Checks if we need to buy items from G.E. (when out of items or timer expired)
     */
    private boolean shouldCheckGEForItems() {
        // Check if we're out of alchable items
        java.util.List<Item> alchableItems = Inventory.all(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        
        // Check if timer has expired
        long timeSinceLastCheck = System.currentTimeMillis() - lastGECheckTime;
        boolean timerExpired = timeSinceLastCheck > GECheck_INTERVAL;
        
        if (alchableItems.isEmpty()) {
            Logger.info("No alchable items in inventory - checking G.E.");
            return true;
        } else if (timerExpired) {
            Logger.info("G.E. check timer expired (" + (timeSinceLastCheck/1000) + "s) - checking G.E.");
            return true;
        }
        
        return false;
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
     * Cleans up old pending offers that are older than 1 hour
     */
    private void cleanupOldPendingOffers() {
        long cutoffTime = System.currentTimeMillis() - (60 * 60 * 1000); // 1 hour
        int removedCount = 0;
        
        Iterator<Map.Entry<String, PendingOffer>> iterator = pendingOffers.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, PendingOffer> entry = iterator.next();
            PendingOffer offer = entry.getValue();
            
            if (offer.timestamp < cutoffTime) {
                Logger.warn("Removing old pending offer: " + offer.itemName + " (age: " + ((System.currentTimeMillis() - offer.timestamp) / 60000) + " minutes)");
                iterator.remove();
                removedCount++;
            }
        }
        
        if (removedCount > 0) {
            Logger.info("Cleaned up " + removedCount + " old pending offers");
        }
        
        lastPendingOfferCleanup = System.currentTimeMillis();
    }
    
    /**
     * Checks if an item is eligible for purchase
     */
    public boolean isItemEligibleForPurchase(String itemName) {
        return itemEligibleForPurchase.getOrDefault(itemName, false);
    }
    
    /**
     * Gets all items that are eligible for purchase
     */
    public String[] getEligibleItemsForPurchase() {
        return itemEligibleForPurchase.entrySet().stream()
            .filter(Map.Entry::getValue)
            .map(Map.Entry::getKey)
            .toArray(String[]::new);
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
     * Checks if an item is in our database
     */
    public static boolean isTrackedItem(String itemName) {
        return ITEM_DATABASE.containsKey(itemName);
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
    
    /**
     * Gets items with high buy limits (125+)
     */
    public static String[] getHighVolumeItems() {
        return ITEM_DATABASE.entrySet().stream()
            .filter(e -> e.getValue().buyLimit >= 125)
            .map(e -> e.getKey())
            .toArray(String[]::new);
    }
    
    /**
     * Gets items with lower buy limits (40-70)
     */
    public static String[] getLowVolumeItems() {
        return ITEM_DATABASE.entrySet().stream()
            .filter(e -> e.getValue().buyLimit <= 70)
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
        for (String itemName : new ArrayList<>(itemsToTry)) {
            ItemData itemData = getItemData(itemName);
            if (itemData != null) {
                int remaining = getRemainingBuyLimit(itemName, itemData.buyLimit);
                if (remaining <= 0) {
                    needsUpdate = true;
                    Logger.info("Item " + itemName + " reached buy limit, will update items to try list");
                    break;
                }
            }
        }
        
        if (needsUpdate) {
            Logger.info("Updating items to try list due to buy limit changes");
            updateItemsToTry(true); // Preserve index when updating due to buy limit changes
        }
    }
    
    /**
     * Initializes the inventory tracking system
     */
    private void initializeInventoryTracking() {
        inventoryTracking.clear();
        totalCasts = 0;
        lastInventoryUpdate = System.currentTimeMillis();
        
        // Record all alchable items in inventory
        List<Item> items = Inventory.all(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        
        for (Item item : items) {
            String itemName = item.getName();
            int quantity = item.getAmount();
            int purchasePrice = getItemPurchasePrice(itemName);
            int alchValue = getHighAlchValue(itemName);
            
            inventoryTracking.add(new InventoryItem(itemName, quantity, purchasePrice, alchValue));
            Logger.info("Tracked inventory item: " + itemName + " x" + quantity + " (baseline: " + quantity + ", price: " + purchasePrice + "gp, alch: " + alchValue + "gp)");
        }
        
        Logger.info("Initialized inventory tracking with " + inventoryTracking.size() + " items");
    }
    
    /**
     * Updates inventory tracking when new items are received
     */
    private void updateInventoryTracking() {
        List<Item> currentItems = Inventory.all(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        
        // Create a map of current item quantities
        Map<String, Integer> currentQuantities = new HashMap<>();
        for (Item item : currentItems) {
            currentQuantities.put(item.getName(), item.getAmount());
        }
        
        Logger.info("=== Inventory Tracking Update ===");
        Logger.info("Current inventory items: " + currentQuantities);
        Logger.info("Tracked items before update: " + inventoryTracking.stream().map(t -> t.name + ":" + t.currentQuantity).collect(Collectors.joining(", ")));
        
        // Update tracked items and detect changes
        for (InventoryItem trackedItem : inventoryTracking) {
            int newQuantity = currentQuantities.getOrDefault(trackedItem.name, 0);
            int consumed = trackedItem.updateQuantity(newQuantity);
            
            Logger.info("Checking " + trackedItem.name + ": baseline=" + trackedItem.baselineQuantity + ", current=" + newQuantity + ", consumed=" + consumed);
            
            if (consumed > 0) {
                totalCasts += consumed;
                itemAlchCount.put(trackedItem.name, itemAlchCount.getOrDefault(trackedItem.name, 0) + consumed);
                Logger.info("*** DETECTED " + consumed + " casts of " + trackedItem.name + " (total casts: " + totalCasts + ") ***");
            }
        }
        
        // Add any new items that weren't tracked before
        for (Item item : currentItems) {
            String itemName = item.getName();
            boolean alreadyTracked = inventoryTracking.stream().anyMatch(tracked -> tracked.name.equals(itemName));
            
            if (!alreadyTracked) {
                int purchasePrice = getItemPurchasePrice(itemName);
                int alchValue = getHighAlchValue(itemName);
                inventoryTracking.add(new InventoryItem(itemName, item.getAmount(), purchasePrice, alchValue));
                Logger.info("Added new tracked item: " + itemName + " x" + item.getAmount() + " (baseline: " + item.getAmount() + ")");
            }
        }
        
        // Remove items that are no longer in inventory
        inventoryTracking.removeIf(tracked -> currentQuantities.getOrDefault(tracked.name, 0) <= 0);
        
        Logger.info("Tracked items after update: " + inventoryTracking.stream().map(t -> t.name + ":" + t.currentQuantity).collect(Collectors.joining(", ")));
        Logger.info("=== End Inventory Tracking Update ===");
        
        lastInventoryUpdate = System.currentTimeMillis();
    }
    
    /**
     * More robust cast detection that checks all alchable items in inventory
     */
    private void detectCastsRobust() {
        List<Item> currentItems = Inventory.all(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        
        // Create a map of current item quantities
        Map<String, Integer> currentQuantities = new HashMap<>();
        for (Item item : currentItems) {
            currentQuantities.put(item.getName(), item.getAmount());
        }
        
        Logger.info("=== Robust Cast Detection ===");
        Logger.info("Current inventory: " + currentQuantities);
        
        // Check all tracked items for consumption
        for (InventoryItem trackedItem : inventoryTracking) {
            int newQuantity = currentQuantities.getOrDefault(trackedItem.name, 0);
            int consumed = trackedItem.updateQuantity(newQuantity);
            
            if (consumed > 0) {
                totalCasts += consumed;
                itemAlchCount.put(trackedItem.name, itemAlchCount.getOrDefault(trackedItem.name, 0) + consumed);
                Logger.info("*** ROBUST DETECTION: " + consumed + " casts of " + trackedItem.name + " (total casts: " + totalCasts + ") ***");
            }
        }
        
        // Also check for any items that might not be tracked but were consumed
        // This handles edge cases where items were added to inventory but not properly tracked
        for (String itemName : currentQuantities.keySet()) {
            boolean isTracked = inventoryTracking.stream().anyMatch(tracked -> tracked.name.equals(itemName));
            if (!isTracked) {
                // This item is in inventory but not tracked - add it
                int quantity = currentQuantities.get(itemName);
                int purchasePrice = getItemPurchasePrice(itemName);
                int alchValue = getHighAlchValue(itemName);
                inventoryTracking.add(new InventoryItem(itemName, quantity, purchasePrice, alchValue));
                Logger.info("Added untracked item to tracking: " + itemName + " x" + quantity);
            }
        }
        
        Logger.info("=== End Robust Cast Detection ===");
    }
    
    /**
     * Updates the baseline quantity for an item when it's purchased from G.E.
     * This ensures we track from the correct starting point after a purchase.
     */
    private void updateBaselineAfterPurchase(String itemName, int purchasedQuantity) {
        for (InventoryItem trackedItem : inventoryTracking) {
            if (trackedItem.name.equals(itemName)) {
                // Update baseline to include the newly purchased items
                trackedItem.baselineQuantity += purchasedQuantity;
                trackedItem.currentQuantity += purchasedQuantity;
                Logger.info("Updated baseline for " + itemName + ": +" + purchasedQuantity + " (new baseline: " + trackedItem.baselineQuantity + ")");
                return;
            }
        }
        
        // If item not tracked yet, add it with the purchased quantity as baseline
        int purchasePrice = getItemPurchasePrice(itemName);
        int alchValue = getHighAlchValue(itemName);
        inventoryTracking.add(new InventoryItem(itemName, purchasedQuantity, purchasePrice, alchValue));
        Logger.info("Added new item to tracking after purchase: " + itemName + " x" + purchasedQuantity + " (baseline: " + purchasedQuantity + ")");
    }
    
    /**
     * Gets the purchase price for an item (from UI input or purchase history)
     */
    private int getItemPurchasePrice(String itemName) {
        if (justAlchMode) {
            int price = itemPurchasePrices.getOrDefault(itemName, 0);
            Logger.info("Just Alch Mode - " + itemName + " price: " + price + "gp");
            return price;
        } else {
            int price = getAveragePrice(itemName);
            Logger.info("G.E. Dynamic Mode - " + itemName + " average price: " + price + "gp");
            return price;
        }
    }
    
    /**
     * Calculates total profit based on consumed items (more accurate)
     */
    private int calculateTotalProfit() {
        int totalProfit = 0;
        
        Logger.info("=== PROFIT CALCULATION DEBUG ===");
        Logger.info("Total consumed items: " + itemAlchCount.size());
        
        // Calculate profit based on consumed items (not current inventory)
        // This is more accurate since we track when items are consumed
        for (Map.Entry<String, Integer> entry : itemAlchCount.entrySet()) {
            String itemName = entry.getKey();
            int consumedCount = entry.getValue();
            Boolean skip = itemSkip.getOrDefault(itemName, false);
            
            // Skip if item is marked as skipped
            if (skip) {
                Logger.info("Skipping " + itemName + " (marked as skip)");
                continue;
            }
            
            // Get the purchase price
            int purchasePrice = getItemPurchasePrice(itemName);
            int alchValue = getHighAlchValue(itemName);
            int natureCost = natureRuneHighPrice;
            
            Logger.info("Item: " + itemName + 
                       ", Consumed: " + consumedCount + 
                       ", Purchase Price: " + purchasePrice + 
                       ", Alch Value: " + alchValue + 
                       ", Nature Cost: " + natureCost);
            
            int itemProfit = (alchValue - purchasePrice - natureCost) * consumedCount;
            totalProfit += itemProfit;
            
            Logger.info("Item profit: " + itemProfit + "gp, Running total: " + totalProfit + "gp");
        }
        
        Logger.info("Final total profit: " + totalProfit + "gp");
        Logger.info("=== END PROFIT CALCULATION DEBUG ===");
        
        return totalProfit;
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
}