package javax.microedition.m3g;

import java.util.ArrayList;
import java.util.List;

public class Group extends Node {
    private final List<Node> children = new ArrayList<Node>();

    public Group() {
    }

    public void addChild(Node child) {
        if (child == null) {
            throw new NullPointerException("child must not be null");
        }
        if (child == this) {
            throw new IllegalArgumentException("Cannot add Group as its own child");
        }
        if (!children.contains(child)) {
            children.add(child);
        }
    }

    public void removeChild(Node child) {
        children.remove(child);
    }

    public int getChildCount() {
        return children.size();
    }

    public Node getChild(int index) {
        return children.get(index);
    }
}
