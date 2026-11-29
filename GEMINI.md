# Project Context: Prism Trust - Smart Attendance System

## System Architecture Plan
The system is divided into three distinct applications connected to a centralized cloud database (e.g., Firebase):
1. **Employee Mobile App (Current Android Project)**: A native Android application built with Kotlin and Jetpack Compose. Used exclusively by employees to record attendance using GPS geofencing and Biometrics (Fingerprint/Face). Features white-labeling per organization (displays the specific organization's name and logo based on a join code).
2. **Organization Web Dashboard (Next Project 1)**: A separate web-based control panel for HR administrators to manage their employees, define GPS geofences, and export attendance reports.
3. **Master Admin Web Dashboard (Next Project 2)**: A separate web-based control panel for the system owner to manage client organizations (like Saba University, Aramco, etc.), subscriptions, and tenant setups.

## Current State of this Workspace
- We are currently focusing on the **Employee Mobile App** in this Android workspace.
- The app uses Room Database for local storage and demonstration, but will eventually connect to the centralized cloud backend.
- It includes features like White-Label branding (changing organization name based on code), Biometric Authentication, Geofencing checks, and Mock Location detection.
- We have fully documented the system architecture, real-world workflow, and future steps in `PRISM_TRUST_SYSTEM_ARCHITECTURE.md`.

## Future Steps
- When opening a new project for the Web Dashboards, the user should provide the `PRISM_TRUST_SYSTEM_ARCHITECTURE.md` file to the new agent to maintain context.
