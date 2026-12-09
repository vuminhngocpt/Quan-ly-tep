package javax.microedition.lcdui;

import java.util.ArrayList;
import java.util.List;

public class ChoiceGroup extends Item implements Choice {
    public static final int EXCLUSIVE = 1;
    public static final int MULTIPLE = 2;
    public static final int IMPLICIT = 3;
    public static final int POPUP = 4;

    public static final int TEXT_WRAP_DEFAULT = 0;
    public static final int TEXT_WRAP_ON = 1;
    public static final int TEXT_WRAP_OFF = 2;

    private static final int DEFAULT_FONT_POLICY = 0;

    private int choiceType;
    private int fitPolicy = TEXT_WRAP_DEFAULT;
    private final List<String> strings = new ArrayList<>();
    private final List<Image> images = new ArrayList<>();
    private final List<Boolean> selectedFlags = new ArrayList<>();
    private final List<Integer> fontPolicies = new ArrayList<>();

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

    public int size() {
        return strings.size();
    }

    public String getString(int elementNum) {
        return strings.get(elementNum);
    }

    public Image getImage(int elementNum) {
        return images.get(elementNum);
    }

    public int append(String stringPart, Image imagePart) {
        int idx = strings.size();
        strings.add(stringPart != null ? stringPart : "");
        images.add(imagePart);
        boolean selectInitial = (choiceType == EXCLUSIVE || choiceType == POPUP) && idx == 0;
        selectedFlags.add(selectInitial);
        fontPolicies.add(DEFAULT_FONT_POLICY);
        return idx;
    }

    public void insert(int elementNum, String stringPart, Image imagePart) {
        strings.add(elementNum, stringPart != null ? stringPart : "");
        images.add(elementNum, imagePart);
        selectedFlags.add(elementNum, false);
        fontPolicies.add(elementNum, DEFAULT_FONT_POLICY);
    }

    public void delete(int elementNum) {
        strings.remove(elementNum);
        images.remove(elementNum);
        selectedFlags.remove(elementNum);
        fontPolicies.remove(elementNum);
    }

    public void deleteAll() {
        strings.clear();
        images.clear();
        selectedFlags.clear();
        fontPolicies.clear();
    }

    public void set(int elementNum, String stringPart, Image imagePart) {
        strings.set(elementNum, stringPart != null ? stringPart : "");
        images.set(elementNum, imagePart);
    }

    public boolean isSelected(int elementNum) {
        if (elementNum < 0 || elementNum >= selectedFlags.size()) {
            return false;
        }
        return selectedFlags.get(elementNum);
    }

    public int getSelectedIndex() {
        for (int i = 0; i < selectedFlags.size(); i++) {
            if (selectedFlags.get(i)) {
                return i;
            }
        }
        return (choiceType == MULTIPLE || strings.isEmpty()) ? -1 : 0;
    }

    public int getSelectedFlags(boolean[] selectedArray_return) {
        if (selectedArray_return == null) {
            return 0;
        }
        int limit = Math.min(selectedArray_return.length, selectedFlags.size());
        int selectedCount = 0;
        for (int i = 0; i < limit; i++) {
            boolean sel = selectedFlags.get(i);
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

    public void setSelectedIndex(int elementNum, boolean selected) {
        if (elementNum < 0 || elementNum >= selectedFlags.size()) {
            return;
        }
        if (choiceType == EXCLUSIVE || choiceType == POPUP) {
            if (selected) {
                for (int i = 0; i < selectedFlags.size(); i++) {
                    selectedFlags.set(i, i == elementNum);
                }
            } else {
                selectedFlags.set(elementNum, false);
            }
        } else {
            selectedFlags.set(elementNum, selected);
        }
    }

    public void setSelectedFlags(boolean[] selectedArray) {
        if (selectedArray == null) {
            return;
        }
        if (choiceType == EXCLUSIVE || choiceType == POPUP) {
            int chosen = -1;
            int limit = Math.min(selectedArray.length, selectedFlags.size());
            for (int i = 0; i < limit; i++) {
                if (selectedArray[i]) {
                    chosen = i;
                    break;
                }
            }
            for (int i = 0; i < selectedFlags.size(); i++) {
                selectedFlags.set(i, i == chosen);
            }
        } else {
            int limit = Math.min(selectedArray.length, selectedFlags.size());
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

    public void setFont(int elementNum, Font font) {
        // Stub font setter for MIDP compatibility
    }

    public Font getFont(int elementNum) {
        return Font.getDefaultFont();
    }
}
