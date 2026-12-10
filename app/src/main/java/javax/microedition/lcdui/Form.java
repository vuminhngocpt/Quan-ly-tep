package javax.microedition.lcdui;

import java.util.ArrayList;
import java.util.List;

public class Form extends Screen {
    private final List<Item> items = new ArrayList<>();
    private ItemCommandListener itemCommandListener;
    private Object itemStateListener;

    public Form(String title) {
        super();
        setTitle(title);
    }

    public Form(String title, Item[] items) {
        this(title);
        if (items != null) {
            for (Item item : items) {
                if (item != null) {
                    this.items.add(item);
                }
            }
        }
    }

    public int append(Item item) {
        if (item == null) {
            throw new NullPointerException("Item is null");
        }
        items.add(item);
        return items.size() - 1;
    }

    public int append(String str) {
        return append(new StringItem(null, str));
    }

    public void insert(int itemNum, Item item) {
        if (item == null) {
            throw new NullPointerException("Item is null");
        }
        int safeIndex = Math.max(0, Math.min(itemNum, items.size()));
        items.add(safeIndex, item);
    }

    public void set(int itemNum, Item item) {
        if (item == null) {
            throw new NullPointerException("Item is null");
        }
        if (itemNum >= 0 && itemNum < items.size()) {
            items.set(itemNum, item);
        } else {
            items.add(item);
        }
    }

    public void delete(int itemNum) {
        if (itemNum >= 0 && itemNum < items.size()) {
            items.remove(itemNum);
        }
    }

    public void deleteAll() {
        items.clear();
    }

    public Item get(int itemNum) {
        if (itemNum < 0 || itemNum >= items.size()) {
            return null;
        }
        return items.get(itemNum);
    }

    public int size() {
        return items.size();
    }

    public void setItemStateListener(Object listener) {
        this.itemStateListener = listener;
    }

    public Object getItemStateListener() {
        return itemStateListener;
    }

    public void setItemCommandListener(ItemCommandListener listener) {
        this.itemCommandListener = listener;
    }

    public ItemCommandListener getItemCommandListener() {
        return itemCommandListener;
    }
}
