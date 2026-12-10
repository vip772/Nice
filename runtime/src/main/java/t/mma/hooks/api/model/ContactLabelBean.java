package t.mma.hooks.api.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Data-only compatibility type. The package and names are part of the pl script ABI. */
public final class ContactLabelBean {
    public final String labelId;
    public final String labelName;
    public final List<String> userNameList;

    public ContactLabelBean(String labelId, String labelName, List<String> userNameList) {
        this.labelId = labelId == null ? "" : labelId;
        this.labelName = labelName == null ? "" : labelName;
        if (userNameList == null || userNameList.isEmpty()) this.userNameList = List.of();
        else if (userNameList.size() == 1) this.userNameList = Collections.singletonList(userNameList.get(0));
        else this.userNameList = new ArrayList<>(userNameList);
    }

    public String getLabelId() { return labelId; }
    public String getId() { return labelId; }
    public String getLabelName() { return labelName; }
    public String getName() { return labelName; }
    public List<String> getUserNameList() { return userNameList; }
    public List<String> getUsernameList() { return userNameList; }
    public List<String> getContactList() { return userNameList; }

    @Override public String toString() {
        return "ContactLabelBean(labelId=" + labelId + ", labelName=" + labelName + ", userNameList=" + userNameList + ")";
    }
}
