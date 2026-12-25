import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

// Custom exception
class BookNotFoundException extends Exception {
    BookNotFoundException(String message) {
        super(message);
    }
}

// Interface
interface Borrowable {
    void issue();
    void giveBack();
}

// Book class
class Book implements Borrowable {
    private String id;
    private String title;
    private String author;
    private boolean available = true;
    private Queue<User> waitList = new LinkedList<>();

    Book(String id, String title, String author) {
        this.id = id;
        this.title = title;
        this.author = author;
    }

    String getId() { return id; }
    String getTitle() { return title; }
    String getAuthor() { return author; }
    boolean isAvailable() { return available; }
    Queue<User> getWaitList() { return waitList; }

    public void issue() { available = false; }
    public void giveBack() { available = true; }

    public String toString() {
        String status = available ? "Available" : "Issued";
        return id + " | " + title + " | " + author + " | " + status;
    }
}

// Abstract class
abstract class User {
    private String id;
    private String name;

    User(String id, String name) {
        this.id = id;
        this.name = name;
    }

    String getId() { return id; }
    String getName() { return name; }

    abstract int maxBooks();
}

class Student extends User {
    Student(String id, String name) { super(id, name); }

    @Override
    int maxBooks() { return 3; }
}

class Faculty extends User {
    Faculty(String id, String name) { super(id, name); }

    @Override
    int maxBooks() { return 5; }
}

class Transaction {
    private Book book;
    private User member;

    Transaction(Book book, User member) {
        this.book = book;
        this.member = member;
    }

    Book getBook() { return book; }
    User getMember() { return member; }

    public String toString() {
        return book.getTitle() + " -> " + member.getName() + " (" + member.getId() + ")";
    }
}

// All library rules are written here.
// Every method is synchronized because the console menu and the web server
// use this same object at the same time.
class LibraryManager {
    static final int ALLOWED_DAYS = 14;
    static final int FINE_PER_DAY = 2;

    private Map<String, Book> books = new LinkedHashMap<>();
    private List<User> members = new ArrayList<>();
    private Set<String> memberIds = new HashSet<>();
    private List<Transaction> issued = new ArrayList<>();
    private List<String> log = new ArrayList<>();   // messages shown on the website

    // prints to the console AND remembers the message for the website
    private void say(String message) {
        System.out.println(message);
        log.add(message);
        if (log.size() > 30) {
            log.remove(0);
        }
    }

    synchronized void addBook(String id, String title, String author) {
        if (books.containsKey(id)) {
            say("Book ID already exists.");
            return;
        }
        books.put(id, new Book(id, title, author));
        say("Book added: " + title);
    }

    synchronized void removeBook(String id) throws BookNotFoundException {
        Book book = findBook(id);
        if (!book.isAvailable()) {
            say("Book is issued, so it cannot be removed.");
            return;
        }
        books.remove(id);
        say("Book removed.");
    }

    synchronized void addMember(User user) {
        if (!memberIds.add(user.getId())) {
            say("Member ID already exists.");
            return;
        }
        members.add(user);
        say("Member added: " + user.getName());
    }

    synchronized Book findBook(String id) throws BookNotFoundException {
        Book book = books.get(id);
        if (book == null) {
            throw new BookNotFoundException("No book found with ID " + id);
        }
        return book;
    }

    synchronized User findMember(String id) {
        for (User u : members) {
            if (u.getId().equals(id)) {
                return u;
            }
        }
        return null;
    }

    synchronized long countBooks(User user) {
        return issued.stream().filter(t -> t.getMember() == user).count();
    }

    synchronized void issueBook(String bookId, String memberId) throws BookNotFoundException {
        Book book = findBook(bookId);
        User user = findMember(memberId);

        if (user == null) {
            say("Member not found.");
        } else if (countBooks(user) >= user.maxBooks()) {
            say("Rejected: borrowing limit of " + user.maxBooks() + " reached.");
        } else if (book.isAvailable()) {
            book.issue();
            issued.add(new Transaction(book, user));
            say("Book issued to " + user.getName());
        } else if (hasBook(user, book)) {
            say("This member already has this book.");
        } else if (book.getWaitList().contains(user)) {
            say("Member is already in the waiting list.");
        } else {
            book.getWaitList().offer(user);
            say("Book not available. Added to waiting list.");
        }
    }

    synchronized boolean hasBook(User user, Book book) {
        return issued.stream().anyMatch(t -> t.getMember() == user && t.getBook() == book);
    }

    synchronized void returnBook(String bookId, int daysKept) throws BookNotFoundException {
        Book book = findBook(bookId);
        Transaction found = null;

        for (Transaction t : issued) {
            if (t.getBook() == book) {
                found = t;
                break;
            }
        }

        if (found == null) {
            say("This book was not issued.");
            return;
        }

        issued.remove(found);
        book.giveBack();
        say("Book returned by " + found.getMember().getName());

        int lateDays = Math.max(0, daysKept - ALLOWED_DAYS);
        say("Late days: " + lateDays + ", Fine: Rs. " + (lateDays * FINE_PER_DAY));

        giveToNextMember(book);
    }

    private void giveToNextMember(Book book) {
        while (!book.getWaitList().isEmpty()) {
            User next = book.getWaitList().poll();
            if (countBooks(next) < next.maxBooks()) {
                book.issue();
                issued.add(new Transaction(book, next));
                say("Book now issued to " + next.getName() + " from waiting list.");
                return;
            }
            say(next.getName() + " skipped (borrowing limit reached).");
        }
    }

    synchronized void search(String word) {
        String key = word.toLowerCase();
        List<Book> result = books.values().stream()
                .filter(b -> b.getId().toLowerCase().equals(key)
                        || b.getTitle().toLowerCase().contains(key)
                        || b.getAuthor().toLowerCase().contains(key))
                .toList();

        if (result.isEmpty()) {
            System.out.println("No matching books.");
        } else {
            result.forEach(System.out::println);
        }
    }

    synchronized void showBooks() {
        if (books.isEmpty()) {
            System.out.println("No books in library.");
        }
        for (Book b : books.values()) {
            System.out.println(b);
        }
    }

    synchronized void showMembers() {
        for (User u : members) {
            System.out.println(u.getId() + " | " + u.getName() + " | "
                    + u.getClass().getSimpleName() + " | Books: " + countBooks(u));
        }
    }

    synchronized void showIssuedBooks() {
        if (issued.isEmpty()) {
            System.out.println("No books are issued.");
        }
        for (Transaction t : issued) {
            System.out.println(t);
        }
    }

    // ---------- Web support ----------

    private static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\"";
    }

    // current library data as JSON, read by the website
    synchronized String stateJson() {
        StringBuilder sb = new StringBuilder("{\"books\":[");
        boolean first = true;
        for (Book b : books.values()) {
            if (!first) sb.append(",");
            first = false;
            sb.append("{\"id\":").append(q(b.getId()))
              .append(",\"title\":").append(q(b.getTitle()))
              .append(",\"author\":").append(q(b.getAuthor()))
              .append(",\"available\":").append(b.isAvailable())
              .append(",\"wait\":[");
            boolean f2 = true;
            for (User u : b.getWaitList()) {
                if (!f2) sb.append(",");
                f2 = false;
                sb.append(q(u.getName()));
            }
            sb.append("]}");
        }
        sb.append("],\"members\":[");
        first = true;
        for (User u : members) {
            if (!first) sb.append(",");
            first = false;
            sb.append("{\"id\":").append(q(u.getId()))
              .append(",\"name\":").append(q(u.getName()))
              .append(",\"type\":").append(q(u.getClass().getSimpleName()))
              .append(",\"max\":").append(u.maxBooks())
              .append(",\"held\":").append(countBooks(u)).append("}");
        }
        sb.append("],\"issued\":[");
        first = true;
        for (Transaction t : issued) {
            if (!first) sb.append(",");
            first = false;
            sb.append("{\"bookId\":").append(q(t.getBook().getId()))
              .append(",\"title\":").append(q(t.getBook().getTitle()))
              .append(",\"member\":").append(q(t.getMember().getName()))
              .append(",\"memberId\":").append(q(t.getMember().getId())).append("}");
        }
        sb.append("],\"log\":[");
        first = true;
        for (String m : log) {
            if (!first) sb.append(",");
            first = false;
            sb.append(q(m));
        }
        return sb.append("]}").toString();
    }

    // runs an action sent from the website
    synchronized void perform(Map<String, String> p) {
        String action = p.getOrDefault("action", "");
        try {
            switch (action) {
                case "addBook":
                    if (blank(p, "id", "title", "author")) break;
                    addBook(p.get("id"), p.get("title"), p.get("author"));
                    break;
                case "removeBook":
                    removeBook(p.getOrDefault("id", ""));
                    break;
                case "addMember":
                    if (blank(p, "id", "name")) break;
                    User u = "Faculty".equals(p.get("kind"))
                            ? new Faculty(p.get("id"), p.get("name"))
                            : new Student(p.get("id"), p.get("name"));
                    addMember(u);
                    break;
                case "issue":
                    issueBook(p.getOrDefault("bookId", ""), p.getOrDefault("memberId", ""));
                    break;
                case "return":
                    try {
                        int days = Integer.parseInt(p.getOrDefault("days", ""));
                        if (days < 0) throw new NumberFormatException();
                        returnBook(p.getOrDefault("bookId", ""), days);
                    } catch (NumberFormatException e) {
                        say("Please enter a valid number of days.");
                    }
                    break;
                default:
                    say("Unknown action.");
            }
        } catch (BookNotFoundException e) {
            say(e.getMessage());
        }
    }

    private boolean blank(Map<String, String> p, String... keys) {
        for (String k : keys) {
            if (p.getOrDefault(k, "").trim().isEmpty()) {
                say("Input cannot be empty.");
                return true;
            }
        }
        return false;
    }
}

// Small web server: serves index.html and the JSON API
class WebServer {
    static void start(LibraryManager library, int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/", ex -> {
            try {
                byte[] page = Files.readAllBytes(Path.of("index.html"));
                send(ex, 200, "text/html; charset=utf-8", page);
            } catch (IOException e) {
                send(ex, 404, "text/plain", "index.html not found next to the program".getBytes());
            }
        });
        server.createContext("/api/state", ex ->
                send(ex, 200, "application/json", library.stateJson().getBytes(StandardCharsets.UTF_8)));
        server.createContext("/api/action", ex -> {
            library.perform(parse(ex.getRequestURI().getRawQuery()));
            send(ex, 200, "application/json", library.stateJson().getBytes(StandardCharsets.UTF_8));
        });

        server.start();
        System.out.println("Website running at http://localhost:" + port);
    }

    private static Map<String, String> parse(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null) return map;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            String value = kv.length > 1 ? kv[1] : "";
            map.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8).trim());
        }
        return map;
    }

    private static void send(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }
}

// Main class with menu
public class LibraryManagementSystem {
    static Scanner sc = new Scanner(System.in);

    static String readText(String message) {
        while (true) {
            System.out.print(message);
            String text = sc.nextLine().trim();
            if (!text.isEmpty()) {
                return text;
            }
            System.out.println("Input cannot be empty.");
        }
    }

    static int readNumber(String message) {
        while (true) {
            try {
                int number = Integer.parseInt(readText(message));
                if (number >= 0) {
                    return number;
                }
                System.out.println("Number cannot be negative.");
            } catch (NumberFormatException e) {
                System.out.println("Please enter a valid number.");
            }
        }
    }

    public static void main(String[] args) throws IOException {
        LibraryManager library = new LibraryManager();

        // sample data
        library.addBook("B1", "Java Programming", "James Gosling");
        library.addBook("B2", "Data Structures", "Mark Weiss");
        library.addBook("B3", "Operating Systems", "Galvin");
        library.addBook("B4", "Computer Networks", "Tanenbaum");
        library.addMember(new Student("S1", "Ravi"));
        library.addMember(new Student("S2", "Priya"));
        library.addMember(new Faculty("F1", "Dr. Kumar"));

        WebServer.start(library, 8080);   // website now reads the same library object

        int choice;
        do {
            System.out.println("\n===== LIBRARY MANAGEMENT SYSTEM =====");
            System.out.println("1. Add Book        2. Remove Book");
            System.out.println("3. Add Member      4. Search Book");
            System.out.println("5. Issue Book      6. Return Book");
            System.out.println("7. Show Books      8. Show Members");
            System.out.println("9. Issued Books    0. Exit");
            choice = readNumber("Enter choice: ");

            try {
                switch (choice) {
                    case 1:
                        library.addBook(readText("Book ID: "), readText("Title: "), readText("Author: "));
                        break;
                    case 2:
                        library.removeBook(readText("Book ID: "));
                        break;
                    case 3:
                        String id = readText("Member ID: ");
                        String name = readText("Name: ");
                        int type = readNumber("Type (1-Student, 2-Faculty): ");
                        if (type == 1) {
                            library.addMember(new Student(id, name));
                        } else if (type == 2) {
                            library.addMember(new Faculty(id, name));
                        } else {
                            System.out.println("Invalid member type.");
                        }
                        break;
                    case 4:
                        library.search(readText("Enter ID, title or author: "));
                        break;
                    case 5:
                        library.issueBook(readText("Book ID: "), readText("Member ID: "));
                        break;
                    case 6:
                        library.returnBook(readText("Book ID: "), readNumber("Days book was kept: "));
                        break;
                    case 7:
                        library.showBooks();
                        break;
                    case 8:
                        library.showMembers();
                        break;
                    case 9:
                        library.showIssuedBooks();
                        break;
                    case 0:
                        System.out.println("Thank you!");
                        break;
                    default:
                        System.out.println("Invalid choice.");
                }
            } catch (BookNotFoundException e) {
                System.out.println(e.getMessage());
            }
        } while (choice != 0);

        System.exit(0);   // also stops the web server
    }
}
