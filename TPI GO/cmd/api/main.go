package main

import (
	"log"
	"os"

	"github.com/dominguez-j/chat/internal/channel"
	"github.com/dominguez-j/chat/internal/message"
	"github.com/dominguez-j/chat/internal/websocket"
	"github.com/gin-gonic/gin"
	swaggerFiles "github.com/swaggo/files"
	ginSwagger "github.com/swaggo/gin-swagger"
	"gorm.io/driver/postgres"
	"gorm.io/gorm"
)

func CORSMiddleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		c.Writer.Header().Set("Access-Control-Allow-Origin", "*")
		c.Writer.Header().Set("Access-Control-Allow-Methods", "*")
		c.Writer.Header().Set("Access-Control-Allow-Headers", "*")
		if c.Request.Method == "OPTIONS" {
			c.AbortWithStatus(204)
			return
		}
		c.Next()
	}
}

func main() {
	dsn := "host=" + os.Getenv("DATABASE_HOST") +
		" user=" + os.Getenv("DATABASE_USER") +
		" password=" + os.Getenv("DATABASE_PASSWORD") +
		" dbname=" + os.Getenv("DATABASE_NAME") +
		" port=" + os.Getenv("DATABASE_PORT")

	db, err := gorm.Open(postgres.Open(dsn), &gorm.Config{})
	if err != nil {
		log.Fatal("Failed to connect to database")
	}

	_ = db.AutoMigrate(&channel.Channel{}, &message.Message{})

	router := gin.Default()
	router.Use(CORSMiddleware())

	router.Static("/docs", "./docs")
	router.GET("/swagger-ui/*any", ginSwagger.WrapHandler(swaggerFiles.Handler, ginSwagger.URL("/docs/openapi.yaml")))
	channelRepo := channel.NewRepository(db)         
	channelSvc := channel.NewService(channelRepo)    
	channelHandler := channel.NewHandler(channelSvc) 

	messageRepo := message.NewRepository(db)         
	messageSvc := message.NewService(messageRepo)    
	messageHandler := message.NewHandler(messageSvc) 

	wsHandler := websocket.NewHandler(channelRepo, messageSvc) 

	api := router.Group("/")           
	channelHandler.RegisterRoutes(api) 
	messageHandler.RegisterRoutes(api) 
	wsHandler.RegisterRoutes(api)      

	port := os.Getenv("PORT") 
	if port == "" {
		port = "8080" 
	}
	_ = router.Run(":" + port) 
}
