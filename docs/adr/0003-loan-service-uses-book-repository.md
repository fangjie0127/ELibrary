# 借阅服务直接使用书目仓储

`LoanService` 直接依赖 `BookRepository`（以及其后的 `Book` 聚合）来翻转副本状态，而不经过
`BookService`，也不引入借阅包自有的端口接口。

这偏离了"包之间只通过 Service 交互"的约定，是有意为之：借阅是一个编排两个聚合的应用服务，而它
需要的聚合行为——`Book.lendCopy()`——属于 `Book`，不属于 `BookService`。走 `BookService` 会让它
长出只为别的包存在的方法；而 `BookLender` 端口加适配器，在只有两个功能包的代码库里是教科书式的
仪式感。

后果：`book` 包的仓储接口成为其公开接口的一部分。如果出现第三个使用方，那才是引入端口的时机。
