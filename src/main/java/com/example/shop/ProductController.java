package com.example.shop;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.PostConstruct;
import java.util.List;

@RestController
public class ProductController {

    private final ProductRepository repo;

    public ProductController(ProductRepository repo) {
        this.repo = repo;
    }

    @PostConstruct
    public void shuruaat() {
        if (repo.count() == 0) {
            repo.save(new Product("Maggi", 20, 10));
            repo.save(new Product("Chips", 10, 15));
            repo.save(new Product("Biscuit", 30, 5));
        }
    }

    @GetMapping("/products")
    public String getProducts() {
        List<Product> products = repo.findAll();
        StringBuilder page = new StringBuilder();
        page.append("<style>")
            .append("body{font-family:Arial;background:#fff3e0;text-align:center;}")
            .append(".card{background:white;width:300px;margin:15px auto;padding:20px;border-radius:15px;box-shadow:0 4px 10px gray;}")
            .append("button{background:#ff7043;color:white;border:none;padding:10px 25px;border-radius:20px;font-size:16px;cursor:pointer;margin:3px;}")
            .append(".hatao{background:#e53935;}")
            .append("input{padding:10px;margin:5px;border-radius:10px;border:1px solid gray;}")
            .append("</style>");
        page.append("<h1>Meri Dukaan</h1>");
        for (Product p : products) {
            page.append("<div class='card'><h2>").append(p.getName()).append("</h2>")
                .append("<p>").append(p.getPrice()).append(" rupaye | stock: ")
                .append(p.getStock()).append("</p>")
                .append("<a href='/buy/").append(p.getId())
                .append("?qty=1'><button>Kharido</button></a>")
                .append("<a href='/delete/").append(p.getId())
                .append("'><button class='hatao'>Hatao</button></a></div>");
        }
        page.append("<div class='card'><h2>Naya Samaan</h2>")
            .append("<form action='/add'>")
            .append("<input name='name' placeholder='Naam, jaise Cold Drink'><br>")
            .append("<input name='price' type='number' placeholder='Daam'><br>")
            .append("<input name='stock' type='number' placeholder='Stock'><br><br>")
            .append("<button>Add Karo</button>")
            .append("</form></div>");
        return page.toString();
    }

    @GetMapping("/add")
    public String add(@RequestParam String name,
                      @RequestParam int price,
                      @RequestParam int stock) {
        repo.save(new Product(name, price, stock));
        return "<script>location='/products'</script>";
    }

    @GetMapping("/delete/{id}")
    public String delete(@PathVariable int id) {
        repo.deleteById(id);
        return "<script>location='/products'</script>";
    }

    @GetMapping("/buy/{id}")
    public String buy(@PathVariable int id, @RequestParam int qty) {
        Product p = repo.findById(id).orElse(null);
        if (p == null) {
            return "Ye samaan nahi hai bhai! <br><a href='/products'>Wapas dukaan pe</a>";
        }
        if (p.getStock() < qty) {
            return "Stock kam hai bhai! <br><a href='/products'>Wapas dukaan pe</a>";
        }
        p.setStock(p.getStock() - qty);
        repo.save(p);
        int total = p.getPrice() * qty;
        return qty + " " + p.getName() + " kharidi, total " + total
            + " rupaye, stock bacha " + p.getStock()
            + "<br><br><a href='/products'>Wapas dukaan pe</a>";
    }
}