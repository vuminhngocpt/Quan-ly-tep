package javax.microedition.lcdui;

import java.util.ArrayList;

public class List extends Screen implements Choice {
    public static final Command SELECT_COMMAND = new Command("Select", Command.SCREEN, 0);

    public static final int EXCLUSIVE = Choice.EXCLUSIVE;
    public static final int MULTIPLE = Choice.MULTIPLE;
    public static final int IMPLICIT = Choice.IMPLICIT;
    public static final int POPUP = Choice.POPUP;

    private final int listType;
    private final java.util.List<String> labels = new ArrayList<String>();
    private final java.util.List<Image> icons = new ArrayList<Image>();
    private final java.util.List<Boolean> selected = new ArrayList<Boolean>();
    private final java.util.List<Font> fonts = new ArrayList<Font>();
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

    public int getType() {
        return listType;
    }

    @Override
    public int size() {
        return labels.size();
    }

    @Override
    public String getString(int elementNum) {
        if (elementNum < 0 || elementNum >= labels.size()) {
            throw new IndexOutOfBoundsException("Invalid elementNum: " + elementNum);
        }
        return labels.get(elementNum);
    }

    @Override
    public Image getImage(int elementNum) {
        if (elementNum < 0 || elementNum >= icons.size()) {
            throw new IndexOutOfBoundsException("Invalid elementNum: " + elementNum);
        }
        return icons.get(elementNum);
    }

    @Override
    public void set(int elementNum, String stringPart, Image imagePart) {
        if (elementNum < 0 || elementNum >= labels.size()) {
            throw new IndexOutOfBoundsException("Invalid elementNum: " + elementNum);
        }
        labels.set(elementNum, stringPart != null ? stringPart : "");
        icons.set(elementNum, imagePart);
    }

    @Override
    public int append(String stringPart, Image imagePart) {
        boolean isFirst = selected.isEmpty();
        labels.add(stringPart != null ? stringPart : "");
        icons.add(imagePart);
        fonts.add(null);
        boolean singleChoice = (listType == EXCLUSIVE || listType == IMPLICIT || listType == POPUP);
        selected.add(singleChoice && isFirst);
        return labels.size() - 1;
    }

    @Override
    public void insert(int elementNum, String stringPart, Image imagePart) {
        if (elementNum < 0 || elementNum > labels.size()) {
            throw new IndexOutOfBoundsException("Invalid elementNum: " + elementNum);
        }
        boolean wasEmpty = selected.isEmpty();
        labels.add(elementNum, stringPart != null ? stringPart : "");
        icons.add(elementNum, imagePart);
        fonts.add(elementNum, null);
        boolean singleChoice = (listType == EXCLUSIVE || listType == IMPLICIT || listType == POPUP);
        selected.add(elementNum, singleChoice && wasEmpty);
    }

    @Override
    public void delete(int elementNum) {
        if (elementNum < 0 || elementNum >= labels.size()) {
            throw new IndexOutOfBoundsException("Invalid elementNum: " + elementNum);
        }
        boolean wasSelected = Boolean.TRUE.equals(selected.get(elementNum));
        labels.remove(elementNum);
        icons.remove(elementNum);
        fonts.remove(elementNum);
        selected.remove(elementNum);

        boolean singleChoice = (listType == EXCLUSIVE || listType == IMPLICIT || listType == POPUP);
        if (singleChoice && wasSelected && !selected.isEmpty()) {
            int fallback = Math.min(elementNum, selected.size() - 1);
            setSelectedIndex(fallback, true);
        }
    }

    @Override
    public void deleteAll() {
        labels.clear();
        icons.clear();
        fonts.clear();
        selected.clear();
    }

    @Override
    public void setSelectedIndex(int elementNum, boolean sel) {
        if (elementNum < 0 || elementNum >= selected.size()) return;
        boolean singleChoice = (listType == EXCLUSIVE || listType == IMPLICIT || listType == POPUP);
        if (singleChoice) {
            if (sel) {
                for (int i = 0; i < selected.size(); i++) {
                    selected.set(i, i == elementNum);
                }
            } else if (Boolean.TRUE.equals(selected.get(elementNum)) && selected.size() > 1) {
                int fallback = (elementNum == 0) ? 1 : 0;
                for (int i = 0; i < selected.size(); i++) {
                    selected.set(i, i == fallback);
                }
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

    @Override
    public int getSelectedFlags(boolean[] selectedArray) {
        if (selectedArray == null) {
            throw new NullPointerException("selectedArray is null");
        }
        if (selectedArray.length < selected.size()) {
            throw new IllegalArgumentException("selectedArray length is smaller than List size");
        }
        for (int i = 0; i < selected.size(); i++) {
            selectedArray[i] = Boolean.TRUE.equals(selected.get(i));
        }
        for (int i = selected.size(); i < selectedArray.length; i++) {
            selectedArray[i] = false;
        }
        int count = 0;
        for (Boolean b : selected) {
            if (Boolean.TRUE.equals(b)) count++;
        }
        return count;
    }

    @Override
    public void setSelectedFlags(boolean[] selectedArray) {
        if (selectedArray == null) {
            throw new NullPointerException("selectedArray is null");
        }
        if (selectedArray.length < selected.size()) {
            throw new IllegalArgumentException("selectedArray length is smaller than List size");
        }
        boolean singleChoice = (listType == EXCLUSIVE || listType == IMPLICIT || listType == POPUP);
        if (singleChoice) {
            int chosen = -1;
            for (int i = 0; i < selected.size(); i++) {
                if (selectedArray[i]) {
                    chosen = i;
                    break;
                }
            }
            if (chosen < 0 && !selected.isEmpty()) {
                chosen = 0;
            }
            for (int i = 0; i < selected.size(); i++) {
                selected.set(i, i == chosen);
            }
        } else {
            for (int i = 0; i < selected.size(); i++) {
                selected.set(i, selectedArray[i]);
            }
        }
    }

    public void setFont(int elementNum, Font font) {
        if (elementNum < 0 || elementNum >= fonts.size()) {
            throw new IndexOutOfBoundsException("Invalid elementNum: " + elementNum);
        }
        fonts.set(elementNum, font);
    }

    public Font getFont(int elementNum) {
        if (elementNum < 0 || elementNum >= fonts.size()) {
            throw new IndexOutOfBoundsException("Invalid elementNum: " + elementNum);
        }
        Font f = fonts.get(elementNum);
        return f != null ? f : Font.getDefaultFont();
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
