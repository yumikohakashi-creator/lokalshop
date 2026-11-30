package com.example.lokalshop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication // [CONFIGURATION & COMPONENT SCANNING] Mengaktifkan auto-konfigurasi Spring Boot & memindai seluruh class @Entity, @Controller, dan Repository
public class LokalshopApplication {

    // [STATIC ENTRY POINT] Method utama yang pertama kali dijalankan JVM untuk menginstansiasi container objek Spring & server Tomcat
    public static void main(String[] args) {
        SpringApplication.run(LokalshopApplication.class, args);
    }
}