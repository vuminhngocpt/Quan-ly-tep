package javax.microedition.lcdui;

import java.util.ArrayList;
import java.util.List;

public class ChoiceGroup extends Item implements Choice {
    public static final int EXCLUSIVE = Choice.EXCLUSIVE;
    public static final int MULTIPLE = Choice.MULTIPLE;
    public static final int IMPLICIT = Choice.IMPLICIT;
    public static final int POPUP = Choice.POPUP;

    public static final int TEXT_WRAP_DEFAULT = Choice.TEXT_WRAP_DEFAULT;
    public static final int TEXT_WRAP_ON = Choice.TEXT_WRAP_ON;
    public static final int TEXT_WRAP_OFF = Choice.TEXT_WRAP_OFF;

    private static final int DEFAULT_FONT_POLICY = 0;

    private final int choiceType;
    private int fitPolicy = TEXT_WRAP_DEFAULT;
    private final List<String> strings = new ArrayList<>();
    private final List<Image> images = new ArrayList<>();
    private final List<Boolean> selectedFlags = new ArrayList<>();
    private final List<Integer> fontPolicies = new ArrayList<>();
    private final List<Font> elementFonts = new ArrayList<>();

    public ChoiceGroup(String label, int choiceType) {
        super(label);
        this.choiceType = choiceType;
    }

    public ChoiceGroup(String label, int choiceType, String[] stringElements, Image[] imageElements) {
        super(label);
        this.choiceType = choiceType;
        int count = stringElements != null ? stringElements.length : 0;
        for (int i = 0; i < count; i++) {
            Image img = (imageElements != null && i < imageElements.length) ? imageElements[i] : null;
            append(stringElements[i], img);
        }
    }

    public int getType() {
        return choiceType;
    }

    @Override
    public int size() {
        return strings.size();
    }

    @Override
    public String getString(int elementNum) {
        checkIndex(elementNum, strings.size());
        return strings.get(elementNum);
    }

    @Override
    public Image getImage(int elementNum) {
        checkIndex(elementNum, images.size());
        return images.get(elementNum);
    }

    @Override
    public int append(String stringPart, Image imagePart) {
        int idx = strings.size();
        strings.add(stringPart != null ? stringPart : "");
        images.add(imagePart);
        boolean selectInitial = (choiceType == EXCLUSIVE || choiceType == POPUP) && idx == 0;
        selectedFlags.add(selectInitial);
        fontPolicies.add(DEFAULT_FONT_POLICY);
        elementFonts.add(null);
        return idx;
    }

    @Override
    public void insert(int elementNum, String stringPart, Image imagePart) {
        if (elementNum < 0 || elementNum > strings.size()) {
            throw new IndexOutOfBoundsException("Invalid elementNum: " + elementNum);
        }
        boolean singleChoice = (choiceType == EXCLUSIVE || choiceType == POPUP);
        boolean selectNew = singleChoice && selectedFlags.isEmpty();
        strings.add(elementNum, stringPart != null ? stringPart : "");
        images.add(elementNum, imagePart);
        selectedFlags.add(elementNum, selectNew);
        fontPolicies.add(elementNum, DEFAULT_FONT_POLICY);
        elementFonts.add(elementNum, null);
    }

    @Override
    public void delete(int elementNum) {
        checkIndex(elementNum, strings.size());
        boolean wasSelected = Boolean.TRUE.equals(selectedFlags.get(elementNum));
        strings.remove(elementNum);
        images.remove(elementNum);
        selectedFlags.remove(elementNum);
        fontPolicies.remove(elementNum);
        elementFonts.remove(elementNum);

        boolean singleChoice = (choiceType == EXCLUSIVE || choiceType == POPUP);
        if (singleChoice && wasSelected && !selectedFlags.isEmpty()) {
            int fallback = Math.min(elementNum, selectedFlags.size() - 1);
            setSelectedIndex(fallback, true);
        }
    }

    @Override
    public void deleteAll() {
        strings.clear();
        images.clear();
        selectedFlags.clear();
        fontPolicies.clear();
        elementFonts.clear();
    }

    @Override
    public void set(int elementNum, String stringPart, Image imagePart) {
        checkIndex(elementNum, strings.size());
        strings.set(elementNum, stringPart != null ? stringPart : "");
        images.set(elementNum, imagePart);
    }

    @Override
    public boolean isSelected(int elementNum) {
        if (elementNum < 0 || elementNum >= selectedFlags.size()) {
            return false;
        }
        return Boolean.TRUE.equals(selectedFlags.get(elementNum));
    }

    @Override
    public int getSelectedIndex() {
        for (int i = 0; i < selectedFlags.size(); i++) {
            if (Boolean.TRUE.equals(selectedFlags.get(i))) {
                return i;
            }
        }
        return (choiceType == MULTIPLE || strings.isEmpty()) ? -1 : 0;
    }

    @Override
    public int getSelectedFlags(boolean[] selectedArray_return) {
        if (selectedArray_return == null) {
            throw new NullPointerException("selectedArray_return is null");
        }
        int limit = Math.min(selectedArray_return.length, selectedFlags.size());
        int selectedCount = 0;
        for (int i = 0; i < limit; i++) {
            boolean sel = Boolean.TRUE.equals(selectedFlags.get(i));
            selectedArray_return[i] = sel;
            if (sel) {
                selectedCount++;
            }
        }
        for (int i = limit; i < selectedArray_return.length; i++) {
            selectedArray_return[i] = false;
        }
        return selectedCount;
    }

    @Override
    public void setSelectedIndex(int elementNum, boolean selected) {
        if (elementNum < 0 || elementNum >= selectedFlags.size()) {
            return;
        }
        if (choiceType == EXCLUSIVE || choiceType == POPUP) {
            if (selected) {
                for (int i = 0; i < selectedFlags.size(); i++) {
                    selectedFlags.set(i, i == elementNum);
                }
            } else if (Boolean.TRUE.equals(selectedFlags.get(elementNum)) && selectedFlags.size() > 1) {
                int fallback = (elementNum == 0) ? 1 : 0;
                for (int i = 0; i < selectedFlags.size(); i++) {
                    selectedFlags.set(i, i == fallback);
                }
            }
        } else {
            selectedFlags.set(elementNum, selected);
        }
    }

    @Override
    public void setSelectedFlags(boolean[] selectedArray) {
        if (selectedArray == null) {
            throw new NullPointerException("selectedArray is null");
        }
        int limit = Math.min(selectedArray.length, selectedFlags.size());
        if (choiceType == EXCLUSIVE || choiceType == POPUP) {
            int chosen = -1;
            for (int i = 0; i < limit; i++) {
                if (selectedArray[i]) {
                    chosen = i;
                    break;
                }
            }
            if (chosen < 0 && !selectedFlags.isEmpty()) {
                chosen = 0;
            }
            for (int i = 0; i < selectedFlags.size(); i++) {
                selectedFlags.set(i, i == chosen);
            }
        } else {
            for (int i = 0; i < limit; i++) {
                selectedFlags.set(i, selectedArray[i]);
            }
        }
    }

    public void setFitPolicy(int fitPolicy) {
        this.fitPolicy = fitPolicy;
    }

    public int getFitPolicy() {
        return fitPolicy;
    }

    @Override
    public void setFont(int elementNum, Font font) {
        checkIndex(elementNum, elementFonts.size());
        elementFonts.set(elementNum, font);
    }

    @Override
    public Font getFont(int elementNum) {
        checkIndex(elementNum, elementFonts.size());
        Font f = elementFonts.get(elementNum);
        return f != null ? f : Font.getDefaultFont();
    }

    private static void checkIndex(int index, int size) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for size " + size);
        }
    }
}
