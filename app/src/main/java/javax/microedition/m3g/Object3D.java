package javax.microedition.m3g;

public abstract class Object3D {
    private int userID;
    private Object userObject;

    protected Object3D() {
    }

    public void setUserID(int userID) {
        this.userID = userID;
    }

    public int getUserID() {
        return userID;
    }

    public void setUserObject(Object userObject) {
        this.userObject = userObject;
    }

    public Object getUserObject() {
        return userObject;
    }

    public int animate(int time) {
        return -1;
    }
}
