package com.example.loginapp.net.model;

import java.util.List;

public class DriverDashboardResponse {
    public boolean success;
    public List<Data> data;

    public static class Data {
        public long id;
        public long driver_id;
        public String order_id;
        public String order_amount;
        public String vendor_payment_type;
        public String status;

        public Task pickup_task;
        public Task delivery_task;
    }

    public static class Task {
        public long id;
        public long transaction_id;
        public String name;
        public String phone;
        public String address;
        public String lat;
        public String lng;
        public String task_type;
        public String task_status;
    }
}