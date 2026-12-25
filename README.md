# Library Management System

A Java library management system with a web interface.

**Live demo:** https://YOUR-USERNAME.github.io/library-management-system/
(The demo runs fully in the browser and resets when you refresh the page.)

## Features
- Add, remove and search books
- Student (max 3 books) and Faculty (max 5 books) members
- Issue and return books, with a fine of Rs. 2 per day after 14 days
- Waiting list for books that are already issued

## Run the Java version
1. Compile: `javac LibraryManagementSystem.java`
2. Run: `java LibraryManagementSystem`
3. Open http://localhost:8080 in your browser.

The console menu and the website share the same data, so a book added in the
console appears on the website within a couple of seconds.

Requires Java 16 or newer. Keep `index.html` in the same folder you run the program from.
