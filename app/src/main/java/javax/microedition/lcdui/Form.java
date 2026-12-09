package javax.microedition.lcdui;

import java.util.ArrayList;
import java.util.List;

public class Form extends Screen {
    private final List<Item> items = new ArrayList<>();
    private ItemCommandListener itemCommandListener;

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
        items.add(itemNum, item);
    }

    public void set(int itemNum, Item item) {
        if (item == null) {
            throw new NullPointerException("Item is null");
        }
        items.set(itemNum, item);
    }

    public void delete(int itemNum) {
        items.remove(itemNum);
    }

    public void deleteAll() {
        items.clear();
    }

    public Item get(int itemNum) {
        return items.get(itemNum);
    }

    public int size() {
        return items.size();
    }

    public void setItemStateListener(Object listener) {
    }

    public void setItemCommandListener(ItemCommandListener listener) {
        this.itemCommandListener = listener;
    }

    public ItemCommandListener getItemCommandListener() {
        return itemCommandListener;
    }

    public interface ItemCommandListener {
        void commandAction(Command c, Item item);
    }
}
