package com.wf.wflib.armor.lab;

import com.wf.wflib.armor.ArmorCatalogue;
import com.wf.wflib.labs.api.LabContent;
import com.wf.wflib.platform.ids.Ids;

public final class ArmorLabContent implements LabContent {
    @Override
    public String id() {
        return "wflib:armor";
    }

    @Override
    public boolean dev(String contentId) {
        return contentId.indexOf(':') > 0 && ArmorCatalogue.isDev(Ids.parse(contentId));
    }
}
