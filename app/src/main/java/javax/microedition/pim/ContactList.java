package javax.microedition.pim;

public interface ContactList extends PIMList {
    Contact createContact();

    void removeContact(Contact contact) throws PIMException;

    int[] getSupportedArrayElements(int stringArrayField);
}
