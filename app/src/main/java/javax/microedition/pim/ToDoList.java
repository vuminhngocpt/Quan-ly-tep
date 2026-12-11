package javax.microedition.pim;

import java.util.Enumeration;

public interface ToDoList extends PIMList {
    ToDo createToDo();

    void removeToDo(ToDo todo) throws PIMException;

    Enumeration items(boolean completed, long startDate, long endDate) throws PIMException;
}
