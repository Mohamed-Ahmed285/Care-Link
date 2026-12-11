package com.example.carelink.model;

public class Account {

    private int accountId;
    private String fullName;
    private String email;
    private String password;
    private Role role;
    private String phone;
    private boolean active;

    public Account(int accountId, String fullName, String email, String password, Role role, String phone, boolean active) {
        this.accountId = accountId;
        this.fullName = fullName;
        this.email = email;
        this.password = password;
        this.role = role;
        this.phone = phone;
        this.active = active;
    }

    public Account(String fullName, String email, String password, Role role, String phone) {
        this(0, fullName, email, password, role, phone, true);
    }

    public int getAccountId() {
        return accountId;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public String getPassword() {
        return password;
    }

    public Role getRole() {
        return role;
    }

    public String getPhone() {
        return phone;
    }

    public boolean isActive() {
        return active;
    }

    public void setAccountId(int accountId) {
        this.accountId = accountId;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
