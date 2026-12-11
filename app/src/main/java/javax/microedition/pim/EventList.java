package javax.microedition.pim;

import java.util.Enumeration;

public interface EventList extends PIMList {
    int OCCURRING = 0;
    int STARTING = 1;
    int ENDING = 2;

    Event createEvent();

    void removeEvent(Event event) throws PIMException;

    Enumeration items(int searchType, long startDate, long endDate, boolean initialEventOnly)
            throws PIMException;
}
