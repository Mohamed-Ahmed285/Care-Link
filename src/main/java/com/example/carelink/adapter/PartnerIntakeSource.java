package com.example.carelink.adapter;
import java.util.List;

//Adapter pattern - TARGET interface.
public interface PartnerIntakeSource {
    List<IntakeParseResult> readRecords();
    String getSourceName();
}
