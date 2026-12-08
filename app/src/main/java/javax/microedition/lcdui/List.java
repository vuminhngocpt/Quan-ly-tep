package javax.microedition.lcdui;

import java.util.ArrayList;
import java.util.ListIterator;

public class List extends Screen implements Choice {
    public static final Command SELECT_COMMAND = new Command("Select", Command.SCREEN, 0);

    private final int listType;
    private final java.util.List<String> labels = new ArrayList<String>();
    private final java.util.List<Image> icons = new ArrayList<Image>();
    private final java.util.List<Boolean> selected = new ArrayList<Boolean>();
    private Command selectCommand = SELECT_COMMAND;
    private int fitPolicy = TEXT_WRAP_DEFAULT;

    public List(String title, int listType) {
        setTitle(title);
        this.listType = listType;
    }

    public List(String title, int listType, String[] stringElements, Image[] imageElements) {
        this(title, listType);
        if (stringElements != null) {
            for (int i = 0; i < stringElements.length; i++) {
                Image img = (imageElements != null && i < imageElements.length) ? imageElements[i] : null;
                append(stringElements[i], img);
            }
        }
    }

    @Override
    public int size() {
        return labels.size();
    }

    @Override
    public String getString(int elementNum) {
        return labels.get(elementNum);
    }

    @Override
    public Image getImage(int elementNum) {
        return icons.get(elementNum);
    }

    @Override
    public void set(int elementNum, String stringPart, Image imagePart) {
        labels.set(elementNum, stringPart != null ? stringPart : "");
        icons.set(elementNum, imagePart);
    }

    @Override
    public int append(String stringPart, Image imagePart) {
        labels.add(stringPart != null ? stringPart : "");
        icons.add(imagePart);
        selected.add(labels.size() == 1);
        return labels.size() - 1;
    }

    @Override
    public void insert(int elementNum, String stringPart, Image imagePart) {
        labels.add(elementNum, stringPart != null ? stringPart : "");
        icons.add(elementNum, imagePart);
        selected.add(elementNum, false);
    }

    @Override
    public void delete(int elementNum) {
        labels.remove(elementNum);
        icons.remove(elementNum);
        selected.remove(elementNum);
    }

    @Override
    public void deleteAll() {
        labels.clear();
        icons.clear();
        selected.clear();
    }

    @Override
    public void setSelectedIndex(int elementNum, boolean sel) {
        if (elementNum < 0 || elementNum >= selected.size()) return;
        if (listType == EXCLUSIVE || listType == IMPLICIT || listType == POPUP) {
            for (int i = 0; i < selected.size(); i++) {
                selected.set(i, i == elementNum && sel);
            }
        } else {
            selected.set(elementNum, sel);
        }
    }

    @Override
    public boolean isSelected(int elementNum) {
        return elementNum >= 0 && elementNum < selected.size() && Boolean.TRUE.equals(selected.get(elementNum));
    }

    @Override
    public int getSelectedIndex() {
        for (int i = 0; i < selected.size(); i++) {
            if (Boolean.TRUE.equals(selected.get(i))) return i;
        }
        return labels.isEmpty() ? -1 : 0;
    }

    public void setSelectCommand(Command command) {
        this.selectCommand = command != null ? command : SELECT_COMMAND;
    }

    public Command getSelectCommand() {
        return selectCommand;
    }

    public void setFitPolicy(int fitPolicy) {
        this.fitPolicy = fitPolicy;
    }

    public int getFitPolicy() {
        return fitPolicy;
    }
}
