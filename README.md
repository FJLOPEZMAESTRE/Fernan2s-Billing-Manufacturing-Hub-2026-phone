<div align="center">

# 📱 Fernan2s Billing & Manufacturing Hub (Mobile)

**Native Android Companion App for Real-Time Multi-Currency Billing, Fiscal Compliance, Inventory Control, and Garment Workshop Operations**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0+-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Android](https://img.shields.io/badge/Android-SDK_34+-3DDC84?style=for-the-badge&logo=android&logoColor=black)](https://developer.android.com/)
[![Firebase](https://img.shields.io/badge/Firebase-Firestore_&_Auth-FFCA28?style=for-the-badge&logo=firebase&logoColor=black)](https://firebase.google.com/)
[![Gradle](https://img.shields.io/badge/Gradle-Kotlin_DSL-02303A?style=for-the-badge&logo=gradle&logoColor=white)](https://gradle.org/)
[![License](https://img.shields.io/badge/Status-Active_Development-D4AF37?style=for-the-badge)](#)

</div>

---

## 📋 Overview

**Fernan2s Billing & Manufacturing Hub (Mobile)** is a native Android application built with **Kotlin** and backed by **Firebase / Cloud Firestore** to extend core ERP, billing, and manufacturing workflows to field sales teams, warehouse operators, and workshop supervisors.

Designed to synchronize seamlessly with the central web platform (`Confecciones-Fernan2s-C.A.`), it enables real-time multi-currency invoicing, fiscal compliance tracking (authorized digital printers & fiscal machines), accounts receivable management, and garment production monitoring directly from mobile devices.

---

## ✨ Key Features

- **💱 Multi-Currency Billing & Invoicing:** Real-time currency conversion, exchange rate locking per transaction, and instant invoice generation.
- **🧾 Fiscal Compliance Engine:** Built-in support for fiscal machine workflows, authorized digital printing integrations, and auditable tax documents.
- **🏭 Workshop & Manufacturing Tracking:** Real-time order status updates across cutting, sewing, quality control, and dispatch stages.
- **📦 Live Inventory & Stock Control:** Barcode/SKU lookup, stock reservations on order creation, and multi-warehouse availability checks.
- **💳 Accounts Receivable (CxC) & Collections:** Field payment registration, partial credit tracking, and automated customer balance updates.
- **🔒 Role-Based Security & Offline Resilience:** Granular `firestore.rules` with automated security rule unit tests (`firestore.test.js`) and local Firestore caching for intermittent connectivity.

---

## 🏗️ Tech Stack & Architecture

| Layer | Technology | Purpose |
| :--- | :--- | :--- |
| **Language & UI** | `Kotlin`, `Android Jetpack` | Native mobile application architecture & reactive UI |
| **Build System** | `Gradle (Kotlin DSL)` | Modular dependency management (`build.gradle.kts`, `settings.gradle.kts`) |
| **Backend & Sync** | `Firebase Cloud Firestore` | Real-time NoSQL document synchronization & offline persistence |
| **Security & Testing** | `Firestore Security Rules`, `Node.js` | Access control enforcement (`firestore.rules`) & rule verification (`firestore.test.js`) |
| **Infrastructure Config** | `Firebase CLI` | Blueprint & project configuration (`firebase.json`, `firebase-blueprint.json`) |

---

## 📂 Project Structure

```text
Fernan2s-Billing-Manufacturing-Hub-2026-phone/
├── app/                          # Android application source code, UI, domain & data layers
├── gradle/                       # Gradle wrapper & version catalog
├── build.gradle.kts              # Top-level Gradle Kotlin DSL build configuration
├── settings.gradle.kts           # Project modules and repository configuration
├── firebase.json                 # Firebase services & emulator configuration
├── firebase-blueprint.json       # Data model & Firebase architecture blueprint
├── firestore.rules               # Role-based Firestore security rules
├── firestore.test.js             # Automated unit tests for Firestore security rules
└── metadata.json                 # Application metadata & build descriptors
