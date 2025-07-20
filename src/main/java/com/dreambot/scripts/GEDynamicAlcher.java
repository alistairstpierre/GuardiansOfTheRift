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

// Add imports at the top:
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.net.HttpURLConnection;
import java.net.URL;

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
    private long lastAfkTime = System.currentTimeMillis();
    private long nextAfkDelay = getNextAfkDelay();
    private int startMagicLevel = 0;
    private int startMagicXP = 0;
    private long startTime = 0;
    private int profitPerAlch = 1200; // Placeholder, can be dynamic per item
    private Map<String, Integer> itemPurchasePrices = new HashMap<>(); // item name -> price
    private Map<String, Boolean> itemSkip = new HashMap<>(); // item name -> skip
    private Map<String, Integer> itemAlchCount = new HashMap<>(); // item name -> alched count
    private Map<String, Integer> itemAlchValues = new HashMap<>(); // item name -> alch value (cached)
    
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
    
    // API Price tracking
    private Map<String, Integer> itemLowPrices = new HashMap<>(); // item name -> low price from DreamBot LivePrices
    private Map<String, Boolean> itemEligibleForPurchase = new HashMap<>(); // item name -> can buy (not at buy limit)
    private long lastPriceUpdate = 0;
    private static final long PRICE_UPDATE_INTERVAL = 3 * 60 * 1000; // 3 minutes in milliseconds
    private long lastGECheck = 0; // Track when we last checked G.E. for items
    
    // Nature rune cost tracking
    private int natureRuneHighPrice = 101; // Default high price for nature runes (will be updated from API)
    private static final int NATURE_RUNE_ID = 561; // Item ID for nature runes
    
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
        // Jewelry items
        ITEM_DATABASE.put("Amulet of strength", new ItemData("Amulet of strength", 1725, 1215, 125, "Higher buy limit, lower profit"));
        ITEM_DATABASE.put("Diamond ring", new ItemData("Diamond ring", 2572, 2115, 10000, "Very high buy limit, lower profit"));
        ITEM_DATABASE.put("Ruby ring", new ItemData("Ruby ring", 1641, 1215, 10000, "Very high buy limit, lower profit"));
    }
    
    private boolean isAfk = false;
    private long afkUntil = 0;
    
    // State system for G.E. Dynamic Alch mode
    private enum ScriptState {
        SETUP,           // Initial setup, showing dialog
        GE_ANALYSIS,     // Analyzing G.E. history
        CHECK_EXISTING_ORDERS, // Check and cancel existing G.E. orders
        ALCHING,         // Ready to start alching
        GE_BUYING,       // Buying items from Grand Exchange
        AFK_BREAK        // Taking AFK break
    }
    private ScriptState currentState = ScriptState.SETUP;
    private volatile boolean geAnalysisComplete = false;
    private boolean inBuyingMode = false; // Track if we're actively in buying mode
    private int ordersToPlace = 3; // Number of orders to place in buying state
    private int failedPurchaseAttempts = 0; // Track failed purchase attempts to prevent infinite loops
    
    // Add at the top with other fields:
    private final Deque<String> lastOrderedItems = new ArrayDeque<>(); // Tracks last 3 ordered items
    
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

    // Add fields:
    private Map<String, Integer> itemNameToId = new HashMap<>();
    private Map<Integer, PriceData> itemIdToPrice = new HashMap<>();

    private static class PriceData {
        public final int high;
        public final int low;
        public PriceData(int high, int low) {
            this.high = high;
            this.low = low;
        }
    }

    @Override
    public void onStart() {
        Logger.info("GEDynamicAlcher started! Loading purchase history and fetching initial prices.");
        startMagicLevel = Skills.getRealLevel(Skill.MAGIC);
        startMagicXP = Skills.getExperience(Skill.MAGIC);
        startTime = System.currentTimeMillis();
        
        // Load purchase history from file
        loadPurchaseHistory();
        
        // Fetch initial prices for all items
        fetchAllItemPrices();
        
        // Print out profitable items analysis
        printProfitableItems();
        
        showCombinedWarningAndPriceDialog();
        
        // Fetch and cache the mapping from the OSRS Wiki
        fetchItemMapping();
        fetchAllItemPricesFromWiki();
        printItemNameDebugInfo();
    }

    private void showCombinedWarningAndPriceDialog() {
        Logger.info("Preparing to show combined warning and price input dialog.");
        
        // Pre-cache all alch values for items in inventory
        preCacheAlchValues();
        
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
                // Clear all price tracking - just alch everything
                itemPurchasePrices.clear();
                itemSkip.clear();
                itemAlchCount.clear();
                started = true;
                currentState = ScriptState.ALCHING; // Go directly to alching
                frame.dispose();
                Logger.info("Just Alch mode started - no price tracking.");
            });
            
            JButton dynamicAlchButton = new JButton("G.E Dynamic Alch");
            dynamicAlchButton.setFont(new Font("Arial", Font.BOLD, 13));
            dynamicAlchButton.addActionListener(e -> {
                Logger.info("User clicked G.E Dynamic Alch. Collecting input values and checking G.E. history.");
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
                        Logger.info("Item: " + name + ", no price entered - will check G.E. history.");
                    }
                }
                started = true;
                currentState = ScriptState.GE_ANALYSIS; // Start G.E. analysis
                geAnalysisComplete = false; // Reset analysis flag
                frame.dispose();
                Logger.info("G.E Dynamic Alch mode started - entering G.E. analysis state.");
                
                // Start G.E. history checking in a separate thread
                new Thread(() -> checkGEHistoryForPrices(itemNames)).start();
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
    
    private void checkGEHistoryForPrices(java.util.List<String> items) {
        Logger.info("Starting G.E. history price check for " + items.size() + " items...");
        
        // Open Grand Exchange
        if (!GrandExchange.isOpen()) {
            Logger.info("Opening Grand Exchange...");
            if (!GrandExchange.open()) {
                Logger.warn("Failed to open Grand Exchange. Using placeholder prices.");
                usePlaceholderPrices(items);
                return;
            }
            Sleep.sleepUntil(() -> GrandExchange.isOpen(), 3000);
            if (!GrandExchange.isOpen()) {
                Logger.warn("Grand Exchange failed to open. Using placeholder prices.");
                usePlaceholderPrices(items);
                return;
            }
        }
        
        Logger.info("Grand Exchange opened successfully. Opening history tab...");
        
        // Open the history tab by clicking on it
        if (!openHistoryTab()) {
            Logger.warn("Failed to open history tab. Using placeholder prices.");
            GrandExchange.close();
            usePlaceholderPrices(items);
            return;
        }
        
        Logger.info("History tab opened successfully. Reading all G.E. history data...");
        
        // Read all G.E. history data once
        Map<String, Integer> foundPrices = readAllGEHistoryData();
        
        // Process each item using the collected data
        for (String itemName : items) {
            // Skip if we already have a manual price entered
            Integer currentPrice = itemPurchasePrices.get(itemName);
            if (currentPrice != null && currentPrice > 0) {
                Logger.info("G.E. History: " + itemName + " - Using manual price: " + currentPrice + " gp");
                continue;
            }
            
            // Check if we found a price for this item
            Integer foundPrice = foundPrices.get(itemName);
            if (foundPrice != null && foundPrice > 0) {
                itemPurchasePrices.put(itemName, foundPrice);
                Logger.info("G.E. History: " + itemName + " - Found purchase price: " + foundPrice + " gp");
            } else {
                // Use placeholder price if no G.E. history found
                ItemData itemData = getItemData(itemName);
                if (itemData != null) {
                    int placeholderPrice = (int)(itemData.highAlchValue * 0.8);
                    itemPurchasePrices.put(itemName, placeholderPrice);
                    Logger.info("G.E. History: " + itemName + " - No history found, using placeholder: " + placeholderPrice + " gp");
                }
            }
        }
        
        Logger.info("G.E. history price check completed. Navigating back to trading window...");
        
        // Click the Exchange button to go back to trading window
        if (!clickExchangeButton()) {
            Logger.warn("Failed to click Exchange button. Closing and reopening G.E.");
            GrandExchange.close();
            Sleep.sleep(1000, 2000);
            if (!GrandExchange.open()) {
                Logger.warn("Failed to reopen Grand Exchange.");
            }
        }
        
        Logger.info("Grand Exchange ready for trading. Starting alching with updated prices.");
        geAnalysisComplete = true;
    }
    
    /**
     * Clicks the Exchange button to navigate back to the trading window from history tab
     */
    private boolean clickExchangeButton() {
        try {
            // Get widget 383 (Grand Exchange main widget)
            Widget geWidget = Widgets.getWidget(383);
            if (geWidget != null && geWidget.isVisible()) {
                // Get child 2 (Exchange button)
                WidgetChild exchangeButton = geWidget.getChild(2);
                if (exchangeButton != null && exchangeButton.isVisible()) {
                    Logger.info("Clicking Exchange button to return to trading window...");
                    if (exchangeButton.interact()) {
                        Sleep.sleep(1000, 2000);
                        Logger.info("Successfully clicked Exchange button");
                        return true;
                    }
                }
            }
            Logger.warn("Exchange button not found or not visible");
            return false;
        } catch (Exception e) {
            Logger.error("Error clicking Exchange button: " + e.getMessage());
            return false;
        }
    }
    
    private boolean openHistoryTab() {
        try {
            Logger.info("Attempting to open G.E. history tab...");
            
            // Wait for G.E. interface to fully load
            Sleep.sleep(1000, 2000);
            

            
            // The G.E. history tab is typically accessed through the main G.E. interface
            // We need to find the "History" button/tab widget
            // Common widget IDs for G.E. history tab (these may need adjustment):
            
            // Try different possible widget combinations for the history tab
            boolean historyOpened = false;
            
            // Method 1: Use the correct widget ID for G.E. history tab
            // Widget 465, 3 is the history tab in G.E.
            if (Widgets.get(465, 3) != null) {
                Logger.info("Found history tab widget at 465,3, attempting to click...");
                if (Widgets.get(465, 3).interact("History")) {
                    Logger.info("Clicked history tab at 465,3 successfully");
                    historyOpened = true;
                } else {
                    Logger.warn("Failed to click history tab at 465,3");
                }
            } else {
                Logger.warn("Could not find history tab widget at 465,3");
            }
            
            // Method 3: Try looking for any widget with "History" text
            if (!historyOpened) {
                Logger.info("Searching for any widget containing 'History' text...");
                // This would require iterating through widgets, but for now we'll use a simpler approach
                // In a full implementation, you'd search through all visible widgets
            }
            
            if (historyOpened) {
                Sleep.sleep(1000, 2000); // Wait for history interface to load
                Logger.info("History tab opened successfully");
                return true;
            } else {
                Logger.warn("Could not find or click history tab widget");
                Logger.info("Available G.E. widgets to check:");
                Logger.info("Try manually opening the history tab and note the widget IDs");
                return false;
            }
            
        } catch (Exception e) {
            Logger.error("Error opening history tab: " + e.getMessage());
            return false;
        }
    }
    

    
    private void usePlaceholderPrices(java.util.List<String> items) {
        for (String itemName : items) {
            Integer currentPrice = itemPurchasePrices.get(itemName);
            if (currentPrice == null || currentPrice == 0) {
                int placeholderPrice = itemName.length() * 100 + random.nextInt(500);
                itemPurchasePrices.put(itemName, placeholderPrice);
                Logger.info("Placeholder: " + itemName + " - Using estimate: " + placeholderPrice + " gp");
            }
        }
    }
    
    private Map<String, Integer> readAllGEHistoryData() {
        Map<String, Integer> foundPrices = new HashMap<>();
        
        try {
            Logger.info("Reading all G.E. history data from widgets...");
            
            // Scan through all possible transaction entries (6 widgets per transaction)
            for (int transactionIndex = 0; transactionIndex < 1000; transactionIndex++) {
                int baseWidgetId = transactionIndex * 6;
                
                try {
                    // Check if the first widget of this transaction exists
                    Object firstWidget = Widgets.get(383, 3, baseWidgetId);
                    if (firstWidget == null) {
                        Logger.info("No more transaction widgets found at index: " + transactionIndex + " (base ID: " + baseWidgetId + ")");
                        break; // Stop when we run out of widgets
                    }
                    

                    
                    // Check if this is a buy transaction (widget 3 of the group)
                    if (isBuyTransaction(baseWidgetId)) {
                        // Extract item name from widget 4 of the group
                        String itemName = extractItemNameFromTransaction(baseWidgetId);
                        // Extract price from widget 6 of the group
                        int price = extractPriceFromTransaction(baseWidgetId);
                        
                        if (itemName != null && !itemName.isEmpty() && price > 0) {
                            foundPrices.put(itemName, price);
                        }
                    }
                    
                } catch (Exception e) {
                    Logger.error("Error processing transaction " + transactionIndex + ": " + e.getMessage());
                }
            }
            
            Logger.info("Finished reading G.E. history. Found " + foundPrices.size() + " buy transactions.");
            
        } catch (Exception e) {
            Logger.error("Error reading G.E. history data: " + e.getMessage());
        }
        
        return foundPrices;
    }
    
    private String extractItemNameFromTransaction(int baseWidgetId) {
        try {
            // Extract item name from widget 4 of the transaction group
            org.dreambot.api.wrappers.widgets.WidgetChild child = Widgets.get(383, 3, baseWidgetId + 3);
            if (child != null) {
                String text = child.getText();
                                    if (text != null && !text.isEmpty()) {
                        // Extract item name from HTML format: <col=ffb83f>Rune platelegs</col><br>x 70
                        // Remove HTML tags and quantity
                        String itemName = text.replaceAll("<col=[^>]*>", "").replaceAll("</col>", "").replaceAll("<br>x [0-9,]+", "");
                        return itemName.trim();
                    }
            }
        } catch (Exception e) {
            Logger.error("Error extracting item name from transaction at base ID " + baseWidgetId + ": " + e.getMessage());
        }
        return null;
    }
    

    
    private boolean isBuyTransaction(int baseWidgetId) {
        try {
            // Check if widget 3 of the transaction group contains "Bought:" text
            org.dreambot.api.wrappers.widgets.WidgetChild child = Widgets.get(383, 3, baseWidgetId + 2);
            if (child != null) {
                String text = child.getText();
                return text.trim().contains("Bought:");
            }
        } catch (Exception e) {
            Logger.error("Error checking buy transaction at base ID " + baseWidgetId + ": " + e.getMessage());
        }
        return false; // Default to false for safety
    }
    

    
    private int extractPriceFromTransaction(int baseWidgetId) {
        try {
            // Extract price from widget 6 of the transaction group
            org.dreambot.api.wrappers.widgets.WidgetChild child = Widgets.get(383, 3, baseWidgetId + 5);
            if (child != null) {
                String text = child.getText();
                                    if (text != null && text.contains("=") && text.contains("each")) {
                        // Extract the "each" price from text like "= 22,475 each"
                        // Find the part after "=" and before "each"
                        int equalsIndex = text.lastIndexOf("=");  // Use lastIndexOf to get the = before the price
                        int eachIndex = text.indexOf("each");
                        if (equalsIndex != -1 && eachIndex != -1 && eachIndex > equalsIndex) {
                            String pricePart = text.substring(equalsIndex + 1, eachIndex).trim();
                            String priceStr = pricePart.replaceAll("[^0-9,]", "").replace(",", "");
                            if (!priceStr.isEmpty()) {
                                return Integer.parseInt(priceStr);
                            }
                        }
                    }
            }
        } catch (Exception e) {
            Logger.error("Error extracting price from transaction at base ID " + baseWidgetId + ": " + e.getMessage());
        }
        return 0; // Return 0 if no valid price found
    }

    @Override
    public int onLoop() {
        if (!started) {
            return 500;
        }
        
        // Check if we should update prices (every 5 minutes)
        if (shouldUpdatePrices()) {
            Logger.info("Updating item prices from API...");
            fetchAllItemPrices();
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
        
        // Handle different script states
        switch (currentState) {
            case SETUP:
                // Still in setup, wait for user input
                return 500;
                
            case GE_ANALYSIS:
                // Waiting for G.E. analysis to complete
                if (geAnalysisComplete) {
                    Logger.info("G.E. analysis complete, transitioning to check existing orders.");
                    currentState = ScriptState.CHECK_EXISTING_ORDERS;
                } else {
                    Logger.info("Waiting for G.E. analysis to complete...");
                    return 1000; // Check every second
                }
                break;
                
            case CHECK_EXISTING_ORDERS:
                // Check and cancel existing G.E. orders
                return handleCheckExistingOrdersState();
                
            case ALCHING:
                // Check if we need to buy items (every 5 minutes or when out of items)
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
                
            case AFK_BREAK:
                // Handle AFK break
                return handleAfkBreak();
        }
        
        return 500;
    }
    
    private int handleAlchingState() {
        // Anti-ban: Occasionally take an AFK break
        long now = System.currentTimeMillis();
        if (isAfk && now < afkUntil) {
            // Still AFK, sleep until next check
            return (int)Math.min(afkUntil - now, 1000);
        }
        if (now - lastAfkTime > nextAfkDelay) {
            currentState = ScriptState.AFK_BREAK;
            return 100;
        }
        
        // Check if we have any alchable items
        List<Item> alchableItems = Inventory.all(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        
        if (alchableItems.isEmpty()) {
            Logger.info("No alchable items found in inventory. Checking existing G.E. orders.");
            currentState = ScriptState.CHECK_EXISTING_ORDERS;
            return 1000;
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
    
    private int handleAfkBreak() {
        long now = System.currentTimeMillis();
        if (isAfk && now < afkUntil) {
            // Still AFK, sleep until next check
            return (int)Math.min(afkUntil - now, 1000);
        }
        
        // Start AFK break
        int afkDuration = 10000 + random.nextInt(50000); // 10–60 seconds
        Logger.info("Anti-ban: Taking AFK break for " + (afkDuration / 1000) + " seconds.");
        isAfk = true;
        afkUntil = now + afkDuration;
        Sleep.sleep(afkDuration);
        isAfk = false;
        lastAfkTime = System.currentTimeMillis();
        nextAfkDelay = getNextAfkDelay();
        
        // Return to checking existing orders state
        currentState = ScriptState.CHECK_EXISTING_ORDERS;
        return 100;
    }
    
    /**
     * Handles the G.E. buying state - places exactly 3 buy offers
     */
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
        
        // Determine how many orders to place based on inventory size
        int totalInventoryItems = getTotalInventoryItems();
        boolean shouldPrioritizeHighVolume = totalInventoryItems < 100;
        int targetOrders = ordersToPlace; // Always use 3 slots, but prioritize high-volume items when inventory is low
        
        // If we have fewer than target active offers, place more
        if (activeOffers < targetOrders) {
            int ordersNeeded = targetOrders - activeOffers;
            Logger.info("Have " + activeOffers + " active offers, need " + ordersNeeded + " more to reach " + targetOrders + " (inventory: " + totalInventoryItems + ", prioritize high volume: " + shouldPrioritizeHighVolume + ")");
            
            // Place the needed number of orders
            List<String> thisRoundOrdered = new ArrayList<>();
            for (int i = 0; i < ordersNeeded; i++) {
                String bestItem = findBestItemForSlot(itemsInSlots);
                if (bestItem != null) {
                    if (placeBuyOffer(-1, bestItem)) { // -1 means let G.E. choose slot
                        itemsInSlots.add(bestItem);
                        thisRoundOrdered.add(bestItem);
                        activeOffers++;
                        Sleep.sleep(1000, 2000); // Wait between offers
                    } else {
                        Logger.warn("Failed to place buy offer for " + bestItem);
                    }
                } else {
                    Logger.warn("No profitable items available for additional offers");
                    break;
                }
            }
            // Update lastOrderedItems with this round's orders (keep only last 3)
            for (String item : thisRoundOrdered) {
                lastOrderedItems.addLast(item);
                if (lastOrderedItems.size() > 3) lastOrderedItems.removeFirst();
            }
            
            // If we couldn't place any offers, go AFK for a longer period
            if (activeOffers == 0) {
                failedPurchaseAttempts++;
                Logger.warn("Could not place any offers - attempt " + failedPurchaseAttempts + ". All items at buy limit or unprofitable.");
                
                if (failedPurchaseAttempts >= 3) {
                    Logger.warn("Too many failed attempts. Going AFK for 10 minutes to let buy limits reset.");
                    GrandExchange.close();
                    currentState = ScriptState.AFK_BREAK;
                    isAfk = true;
                    afkUntil = System.currentTimeMillis() + (10 * 60 * 1000); // 10 minutes
                    failedPurchaseAttempts = 0; // Reset counter
                    return 1000;
                } else {
                    Logger.info("Going AFK for 2 minutes before trying again.");
                    GrandExchange.close();
                    currentState = ScriptState.AFK_BREAK;
                    isAfk = true;
                    afkUntil = System.currentTimeMillis() + (2 * 60 * 1000); // 2 minutes
                    return 1000;
                }
            }
            
            // Reset failed attempts counter if we successfully placed offers
            failedPurchaseAttempts = 0;
            
            return 2000; // Wait a bit after placing offers
        }
        
        // We have 3 active offers, check if we have items to alch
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
            lastGECheck = System.currentTimeMillis();
            return 1000;
        }
        
        // No items to alch, go AFK for 1 minute then check orders again
        Logger.info("No alchable items available. Going AFK for 1 minute then checking orders again.");
        GrandExchange.close();
        currentState = ScriptState.AFK_BREAK;
        isAfk = true;
        afkUntil = System.currentTimeMillis() + 60000; // 1 minute
        return 1000;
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
        // Check each tracked item for inventory changes
        for (String itemName : getAllItemNames()) {
            int currentQuantity = inventoryAfterCollection.getOrDefault(itemName, 0);
            int previousQuantity = inventoryBeforeCollection.getOrDefault(itemName, 0);
            if (currentQuantity > previousQuantity) {
                int quantityReceived = currentQuantity - previousQuantity;
                Logger.info("Detected inventory change: " + itemName + " +" + quantityReceived + " (was " + previousQuantity + ", now " + currentQuantity + ")");
                // Find a matching pending offer for this item
                String completedOfferKey = null;
                PendingOffer matchingOffer = null;
                for (Map.Entry<String, PendingOffer> entry : pendingOffers.entrySet()) {
                    PendingOffer offer = entry.getValue();
                    if (offer.itemName.equals(itemName)) {
                        completedOfferKey = entry.getKey();
                        matchingOffer = offer;
                        break;
                    }
                }
                if (matchingOffer != null) {
                    // Record the actual quantity received (not the offered quantity)
                    recordPurchase(itemName, quantityReceived, matchingOffer.pricePerItem);
                    // Check if this was a partial completion
                    if (quantityReceived < matchingOffer.quantity) {
                        // Partial completion - update the pending offer with remaining quantity
                        int remainingQuantity = matchingOffer.quantity - quantityReceived;
                        matchingOffer.quantity = remainingQuantity;
                        Logger.info("Partial completion: " + quantityReceived + "x " + itemName + " received, " + remainingQuantity + " still pending");
                    } else {
                        // Full completion - remove the pending offer
                        pendingOffers.remove(completedOfferKey);
                        Logger.info("Full completion: " + quantityReceived + "x " + itemName + " received (offered: " + matchingOffer.quantity + ")");
                    }
                    Logger.info("Recorded completed purchase: " + quantityReceived + "x " + itemName + " at " + matchingOffer.pricePerItem + " gp each");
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
                Logger.info("Cancelling offer for " + item.getName() + " in slot " + slot);
                if (GrandExchange.cancelOffer(slot)) {
                    Sleep.sleep(500, 1000);
                    cancelledAny = true;
                }
            }
        }
        
        if (cancelledAny) {
            Logger.info("Cancelled all existing purchase orders. Collecting any completed items.");
            // Collect any items that were completed before cancellation
            if (GrandExchange.isReadyToCollect()) {
                GrandExchange.collect();
                Sleep.sleep(500, 1000);
            }
        } else {
            Logger.info("No existing orders to cancel.");
        }
        
        return cancelledAny;
    }
    
    /**
     * Fills empty buy slots with offers for the most profitable items
     */
    private boolean fillEmptyBuySlots() {
        // Get list of items currently in buy slots
        Set<String> itemsInSlots = new HashSet<>();
        GrandExchangeItem[] items = GrandExchange.getItems();
        
        for (int i = 0; i < items.length; i++) {
            GrandExchangeItem item = items[i];
            if (item != null && item.getName() != null && !item.getName().isEmpty()) {
                itemsInSlots.add(item.getName());
            }
        }
        
        // Find empty buy slots
        for (int slot = 0; slot < 8; slot++) {
            if (!GrandExchange.slotContainsItem(slot)) {
                // Find the most profitable item not already in a slot
                String bestItem = findBestItemForSlot(itemsInSlots);
                if (bestItem != null) {
                    Logger.info("Placing buy offer for " + bestItem + " in slot " + slot);
                    if (placeBuyOffer(slot, bestItem)) {
                        itemsInSlots.add(bestItem);
                        return true; // Successfully placed offer
                    } else {
                        Logger.warn("Failed to place buy offer for " + bestItem + " in slot " + slot);
                    }
                } else {
                    Logger.info("No profitable items available for slot " + slot);
                }
            }
        }
        
        return false; // No empty slots or couldn't place offers
    }
    
    /**
     * Finds the best item to buy that's not already in a slot or in the recent orders
     */
    private String findBestItemForSlot(Set<String> itemsInSlots) {
        // Create a list of items with profit data
        java.util.List<ProfitItem> profitItems = new ArrayList<>();
        for (String itemName : getAllItemNames()) {
            if (lastOrderedItems.contains(itemName)) continue; // Skip recently ordered items
            ItemData itemData = getItemData(itemName);
            if (itemData != null && !itemsInSlots.contains(itemName)) {
                int alchValue = itemData.highAlchValue;
                int avgPrice = getItemAveragePrice(itemName); // This now contains average price
                int natureCost = natureRuneHighPrice;
                int grossProfit = alchValue - avgPrice;
                int netProfit = grossProfit - natureCost;
                int buyLimit = itemData.buyLimit;
                int purchased = getTotalPurchased(itemName);
                int remaining = getRemainingBuyLimit(itemName, buyLimit);
                // Only include items that we can actually buy (remaining > 0)
                if (remaining > 0 && netProfit > 0) {
                    profitItems.add(new ProfitItem(itemName, alchValue, avgPrice, natureCost, netProfit, buyLimit, purchased, remaining, true));
                    // Logger.info("Eligible item: " + itemName + " (remaining: " + remaining + ", profit: " + netProfit + ")");
                } else {
                    Logger.info("Skipping " + itemName + " (remaining: " + remaining + ", profit: " + netProfit + ")");
                }
            }
        }
        // Sort by net profit (highest first)
        profitItems.sort((a, b) -> Integer.compare(b.netProfit, a.netProfit));
        // Return the most profitable item
        if (profitItems.isEmpty()) {
            Logger.warn("No eligible items found for purchase!");
            return null;
        }
        String bestItem = profitItems.get(0).name;
        Logger.info("Selected best item: " + bestItem + " with " + profitItems.get(0).remaining + " remaining and " + profitItems.get(0).netProfit + " profit");
        return bestItem;
    }
    
    /**
     * Gets the total number of items in inventory (excluding coins and nature runes)
     */
    private int getTotalInventoryItems() {
        return Inventory.count(item -> item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune"));
    }
    
    /**
     * Places a buy offer for an item in the specified slot
     */
    private boolean placeBuyOffer(int slot, String itemName) {
        // Use the direct buyItem method instead of opening screens
        ItemData itemData = getItemData(itemName);
        if (itemData != null) {
            int buyLimit = itemData.buyLimit;
            int remaining = getRemainingBuyLimit(itemName, buyLimit);
            
            // Check if we should buy large quantities for high-volume items when inventory is low
            int totalInventoryItems = getTotalInventoryItems();
            boolean isHighVolumeItem = buyLimit >= 10000;
            boolean shouldBuyLargeQuantity = totalInventoryItems < 100 && isHighVolumeItem;
            
            int quantityToBuy;
            if (shouldBuyLargeQuantity) {
                // Buy 1000 for high-volume items when inventory is low
                quantityToBuy = Math.min(1000, Math.min(buyLimit, remaining));
                Logger.info("Low inventory detected (" + totalInventoryItems + " items) - buying large quantity for high-volume item: " + quantityToBuy);
            } else {
                // Normal quantity calculation
                quantityToBuy = Math.min(buyLimit, remaining);
            }
            
            if (quantityToBuy > 0) {
                // Set price to average price minus nature rune cost (no buffer)
                int avgPrice = getItemAveragePrice(itemName); // This now contains average price
                int offerPrice = avgPrice;
                
                Logger.info("Placing offer for " + itemName + ": " + quantityToBuy + " @ " + offerPrice + "gp each (alch value: " + itemData.highAlchValue + ", net profit: " + (itemData.highAlchValue - offerPrice - natureRuneHighPrice) + ", high volume: " + isHighVolumeItem + ")");
                
                // Use the direct buyItem method
                if (GrandExchange.buyItem(itemName, quantityToBuy, offerPrice)) {
                    // Track this as a pending offer instead of recording immediately
                    String offerKey = itemName + "_" + System.currentTimeMillis();
                    pendingOffers.put(offerKey, new PendingOffer(itemName, quantityToBuy, offerPrice, slot));
                    Logger.info("Successfully placed buy offer for " + itemName + " (pending completion)");
                    return true;
                } else {
                    Logger.warn("Failed to place buy offer for " + itemName);
                }
            } else {
                Logger.info("Cannot buy " + itemName + " - buy limit reached or no remaining quantity");
            }
        } else {
            Logger.warn("Item data not found for " + itemName);
        }
        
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
        int totalProfit = 0;
        int totalCasts = 0;
        for (Map.Entry<String, Integer> entry : itemAlchCount.entrySet()) {
            String name = entry.getKey();
            int count = entry.getValue();
            Integer price = itemPurchasePrices.get(name);
            Boolean skip = itemSkip.getOrDefault(name, false);
            
            // Always count casts, regardless of price
            totalCasts += count;
            
            // Only calculate profit if we have a price and item isn't skipped
            if (price != null && !skip) {
                int alchValue = getAlchValue(name);
                totalProfit += (alchValue - price) * count;
            }
        }
        int profitPerHour = hours > 0 ? (int)(totalProfit / hours) : 0;
        int castsPerHour = hours > 0 ? (int)(totalCasts / hours) : 0;
        
        // Calculate G.E. check countdown
        long timeSinceLastGECheck = System.currentTimeMillis() - lastGECheck;
        long timeUntilNextGECheck = (3 * 60 * 1000) - timeSinceLastGECheck; // 3 minutes
        int secondsUntilGECheck = (int)(timeUntilNextGECheck / 1000);
        if (secondsUntilGECheck < 0) secondsUntilGECheck = 0;
        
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
        g.setColor(isAfk ? Color.PINK : Color.LIGHT_GRAY);
        if (isAfk && afkUntil > System.currentTimeMillis()) {
            long secLeft = (afkUntil - System.currentTimeMillis()) / 1000;
            g.drawString("AFK: Yes (" + secLeft + "s)", 16, y);
        } else {
            g.drawString("AFK: No", 16, y);
        }
        y += 18;
        
        // Show G.E. check countdown
        g.setColor(Color.MAGENTA);
        g.drawString("G.E. Check: " + formatTime(secondsUntilGECheck * 1000), 16, y); y += 18;
        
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

    private long getNextAfkDelay() {
        // Next AFK break in 2–5 minutes
        return 120000 + random.nextInt(180000);
    }
    
    /**
     * Pre-caches alch values for all items in inventory
     */
    private void preCacheAlchValues() {
        Logger.info("Pre-caching alch values for all items in inventory...");
        java.util.List<Item> items = Inventory.all(item -> item != null && !item.getName().equalsIgnoreCase("Coins") && !item.getName().equalsIgnoreCase("Nature rune"))
            .stream().collect(Collectors.toList());
        
        for (Item item : items) {
            String name = item.getName();
            if (!itemAlchValues.containsKey(name)) {
                int alchValue = item.getHighAlchValue();
                itemAlchValues.put(name, alchValue);
                Logger.info("Pre-cached alch value for '" + name + "': " + alchValue + " gp");
            }
        }
        Logger.info("Finished pre-caching " + itemAlchValues.size() + " alch values.");
    }
    
    /**
     * Gets the high alchemy value for an item from cache, or calculates it once if not cached
     * @param name The item name
     * @return The high alchemy value, or 1200 if not found
     */
    private int getAlchValue(String name) {
        // Check cache first
        if (itemAlchValues.containsKey(name)) {
            return itemAlchValues.get(name);
        }
        
        // Calculate and cache the value
        try {
            // Try to get the item from inventory first to get its ID
            Item inventoryItem = Inventory.get(invItem -> invItem != null && invItem.getName().equalsIgnoreCase(name));
            if (inventoryItem != null) {
                int alchValue = inventoryItem.getHighAlchValue();
                itemAlchValues.put(name, alchValue);
                Logger.info("Cached alch value for '" + name + "': " + alchValue + " gp");
                return alchValue;
            } else {
                // Fallback: try to create item from name (this might not work for all items)
                Logger.warn("Could not find item in inventory for alch value: " + name);
                itemAlchValues.put(name, 1200); // Cache default fallback
                return 1200; // Default fallback
            }
        } catch (Exception e) {
            Logger.warn("Error getting alch value for '" + name + "': " + e.getMessage());
            itemAlchValues.put(name, 1200); // Cache default fallback
            return 1200; // Default fallback
        }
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
        // Remove skip check here; always alch
        Integer price = itemPurchasePrices.get(toAlch.getName());
        if (Magic.canCast(Normal.HIGH_LEVEL_ALCHEMY)) {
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
                        alchCount++;
                        // Track per-item alch count for profit
                        itemAlchCount.put(toAlch.getName(), itemAlchCount.getOrDefault(toAlch.getName(), 0) + 1);
                        Logger.info("Successfully alched '" + toAlch.getName() + "'.");
                        // Optimized: Faster post-alch delay (200–400ms)
                        Sleep.sleep(200 + random.nextInt(200)); // 200–400ms
                    } else {
                        Logger.info("Failed to interact with item for alching.");
                    }
                } else {
                    Logger.info("Spell selection timed out.");
                }
            } else {
                Logger.info("Failed to cast High Alchemy spell.");
            }
        } else {
            Logger.warn("Cannot cast High Alchemy (missing runes or requirements).");
            // TODO: Add logic to restock nature runes
            return true;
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
        return history != null ? history.getAveragePrice() : 0;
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
    
    // API Price Management Methods
    
    /**
     * Fetches prices for all items in our database
     */
    private void fetchAllItemPrices() {
        Logger.info("Fetching prices for all " + ITEM_DATABASE.size() + " items and nature runes from G.E. API...");
        
        try {
            // Get all item names from our database
            String[] allItems = getAllItemNames();
            
            // Fetch prices for all items
            Map<String, Integer> newPrices = fetchPricesFromAPI(allItems);
            
            // Update our price cache
            itemLowPrices.clear();
            itemLowPrices.putAll(newPrices);
            
            // Fetch nature rune price
            fetchNatureRunePrice();
            
            // Update eligibility based on buy limits
            updatePurchaseEligibility();
            
            lastPriceUpdate = System.currentTimeMillis();
            Logger.info("Successfully fetched prices for " + itemLowPrices.size() + " items and nature runes");
            
        } catch (Exception e) {
            Logger.error("Error fetching item prices: " + e.getMessage());
        }
    }
    
    /**
     * Fetches prices for specific items using DreamBot's LivePrices API
     */
    private Map<String, Integer> fetchPricesFromAPI(String[] itemNames) {
        Map<String, Integer> prices = new HashMap<>();
        
        for (String itemName : itemNames) {
            try {
                // Get the average price from G.E.
                int avgPrice = LivePrices.get(itemName);
                if (avgPrice > 0) {
                    prices.put(itemName, avgPrice);
                } else {
                    // Fallback to placeholder price
                    ItemData itemData = getItemData(itemName);
                    if (itemData != null) {
                        int placeholderPrice = (int)(itemData.highAlchValue * 0.8);
                        prices.put(itemName, placeholderPrice);
                    }
                }
            } catch (Exception e) {
                // Fallback to placeholder price on error
                ItemData itemData = getItemData(itemName);
                if (itemData != null) {
                    int placeholderPrice = (int)(itemData.highAlchValue * 0.8);
                    prices.put(itemName, placeholderPrice);
                }
            }
        }
        
        return prices;
    }
    

    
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
     * Checks if we need to update prices (every 5 minutes)
     */
    private boolean shouldUpdatePrices() {
        return System.currentTimeMillis() - lastPriceUpdate > PRICE_UPDATE_INTERVAL;
    }
    
    /**
     * Checks if we need to buy items from G.E. (every 5 minutes or when out of items)
     */
    private boolean shouldCheckGEForItems() {
        // Check every 3 minutes
        long timeSinceLastCheck = System.currentTimeMillis() - lastGECheck;
        if (timeSinceLastCheck > 3 * 60 * 1000) { // 3 minutes
            return true;
        }
        
        // Check if we're out of alchable items
        java.util.List<Item> alchableItems = Inventory.all(item -> 
            item != null && 
            !item.getName().equalsIgnoreCase("Coins") && 
            !item.getName().equalsIgnoreCase("Nature rune")
        );
        
        return alchableItems.isEmpty();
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
     * Gets the low price for an item
     */
    public int getItemLowPrice(String itemName) {
        return itemLowPrices.getOrDefault(itemName, 0);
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
     * Fetches nature rune price using DreamBot's LivePrices API
     */
    private void fetchNatureRunePrice() {
        try {
            int highPrice = LivePrices.getHigh("Nature rune");
            if (highPrice > 0) {
                natureRuneHighPrice = highPrice;
                Logger.info("Updated nature rune high price from G.E.: " + natureRuneHighPrice + " gp");
            } else {
                Logger.warn("Could not get nature rune price from G.E., using default: " + natureRuneHighPrice + " gp");
            }
        } catch (Exception e) {
            Logger.error("Error fetching nature rune price: " + e.getMessage());
            Logger.info("Using default nature rune price: " + natureRuneHighPrice + " gp");
        }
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

    // Fetch and cache the mapping from the OSRS Wiki
    private void fetchItemMapping() {
        try {
            Logger.info("Fetching OSRS Wiki item mapping...");
            URL url = new URL("https://prices.runescape.wiki/api/v1/osrs/mapping");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; GEDynamicAlcher/1.0)");
            JSONArray arr = new JSONArray(new JSONTokener(conn.getInputStream()));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                String name = obj.getString("name").toLowerCase().trim();
                int id = obj.getInt("id");
                itemNameToId.put(name, id);
            }
            Logger.info("Fetched " + itemNameToId.size() + " item mappings from OSRS Wiki.");
        } catch (Exception e) {
            Logger.warn("Error fetching item mapping: " + e.getMessage());
        }
    }

    // Fetch and cache prices for all item IDs in bulk
    private void fetchAllItemPricesFromWiki() {
        try {
            Logger.info("Fetching prices from OSRS Wiki for all items (one request per item)...");
            int fetched = 0;
            for (ItemData item : ITEM_DATABASE.values()) {
                String urlStr = "https://prices.runescape.wiki/api/v1/osrs/latest?id=" + item.id;
                Logger.info("Fetching price for ID " + item.id + " (" + item.name + "): " + urlStr);
                try {
                    URL url = new URL(urlStr);
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(10000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; GEDynamicAlcher/1.0)");
                    JSONObject root = new JSONObject(new JSONTokener(conn.getInputStream()));
                    Logger.info("Raw JSON response for ID " + item.id + ": " + root.toString());
                    JSONObject data = root.getJSONObject("data");
                    JSONObject priceObj = data.getJSONObject(String.valueOf(item.id));
                    int high = priceObj.optInt("high", 0);
                    int low = priceObj.optInt("low", 0);
                    itemIdToPrice.put(item.id, new PriceData(high, low));
                    fetched++;
                } catch (Exception e) {
                    Logger.warn("Error fetching price for ID " + item.id + " (" + item.name + "): " + e.getMessage());
                }
            }
            Logger.info("Fetched prices for " + fetched + " items from OSRS Wiki.");
        } catch (Exception e) {
            Logger.warn("Error in fetchAllItemPricesFromWiki: " + e.getMessage());
        }
    }

    // Lookup average price (use high for buy, low for sell)
    private int getItemAveragePrice(String itemName) {
        ItemData itemData = getItemData(itemName);
        if (itemData == null) return 0;
        PriceData pd = itemIdToPrice.get(itemData.id);
        if (pd == null) return 0;
        return pd.high > 0 ? pd.high : pd.low;
    }

    // Add this test method:
    private void printItemNameDebugInfo() {
        Logger.info("=== Normalized item names in database ===");
        for (String name : getAllItemNames()) {
            Logger.info("DB: '" + name + "' (normalized: '" + name.toLowerCase().trim() + "')");
        }
        Logger.info("=== First 20 keys from OSRS Wiki mapping ===");
        int count = 0;
        for (String key : itemNameToId.keySet()) {
            Logger.info("Mapping: '" + key + "'");
            count++;
            if (count >= 20) break;
        }
    }
} 