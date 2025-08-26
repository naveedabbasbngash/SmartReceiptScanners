📲 Smart Receipt Scanner

Smart Receipt Scanner is a modern Android app built with Jetpack Compose and ML Kit OCR that automatically scans, parses, and generates professional PDF receipts from Easypaisa, JazzCash, and BankIslami slips.

The app provides a unified receipt experience while keeping provider-specific fields intact (e.g., Transaction ID, Account Numbers, Raast Transfers, Fee Charges).

⸻

✨ Features

	•	📷 OCR Receipt Scanning
	•	Capture receipts via camera or gallery.
	•	Powered by Google ML Kit for accurate text recognition.
	•	🤖 Smart Parsing Engine
	•	Template-aware parsers for Easypaisa, JazzCash, and BankIslami.
	•	Auto-detects provider and extracts key fields:
	•	Transaction ID (TID)
	•	Date & Time
	•	Sender / Receiver
	•	Account Numbers
	•	Bank Name
	•	Transaction Type & Fee Charges (BankIslami)
	•	🧾 Receipt Management
	•	Save receipts locally with Room Database.
	•	View, search, and filter receipts by date, account, bank, or amount.
	•	Delete unwanted records anytime.
	•	📑 PDF Receipt Generation
	•	Always generates professional, Easypaisa-style receipts for consistency.
	•	Automatically adapts layout for:
	•	JazzCash & BankIslami (adds account numbers under names).
	•	Easypaisa (simpler single-line format).
	•	Provider-specific footer branding (NC MMBL / NC BKIP / blank).
	•	📤 Sharing & Export
	•	Share receipts as PDF directly via WhatsApp, Email, or other apps.
	•	“View Receipt” before sharing.
	•	🎨 Modern UI (Jetpack Compose)
	•	Clean, responsive Material 3 design.
	•	Stylish buttons, cards, and interactive filters.

⸻

🛠 Tech Stack

	•	Language: Kotlin
	•	UI: Jetpack Compose + Material 3
	•	OCR: Google ML Kit (on-device text recognition)
	•	Database: Room (with Flow & ViewModel)
	•	PDF Export: Android PdfDocument API
	•	Architecture: MVVM + Repository pattern

⸻

🚀 How It Works

	1.	Select or capture a receipt image.
	2.	OCR engine extracts text.
	3.	Parser auto-detects provider & extracts fields.
	4.	Data is shown on screen for editing & saving.
	5.	User can Save → View → Share PDF instantly.
