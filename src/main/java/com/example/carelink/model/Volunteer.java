package com.example.carelink.model;

public class Volunteer {

    private int volunteerId;
    private int accountId;
    private String notes;
    private String fullName;
    private String email;

    // Used when creating a new volunteer
    public Volunteer(int accountId, String notes) {
        this.accountId = accountId;
        this.notes = notes;
    }

    // Used when retrieving a volunteer from the database
    public Volunteer(int volunteerId, int accountId, String notes) {
        this.volunteerId = volunteerId;
        this.accountId = accountId;
        this.notes = notes;
    }

    public int getVolunteerId() {
        return volunteerId;
    }

    public int getAccountId() {
        return accountId;
    }

    public String getNotes() {
        return notes;
    }

    public void setVolunteerId(int volunteerId) {
        this.volunteerId = volunteerId;
    }

    /** Name of the volunteer's account (filled when loaded together with the account). */
    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public void setAccountDetails(String fullName, String email) {
        this.fullName = fullName;
        this.email = email;
    }
}
