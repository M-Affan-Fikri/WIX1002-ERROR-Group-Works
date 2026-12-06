/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.mycompany.viva2;
import java.util.*;

/**
 *
 * @author fawwa
 */
public class q2 {
    
    public static String compress(String message){
        char[]chars= message.toCharArray();
        String result = "";
        int count = 1 ;
        
        for(int i = 0 ; i < chars.length ; i++){
            boolean isuppercase = Character.isUpperCase(chars[i]);
            if (isuppercase = false) break;
            else {
            if (i + 1 < chars.length && chars[i] == chars[i + 1]) {
                    count++;
                } else {
                    result += chars[i] + "" + count;
                    count = 1; 
                }
            }
        }
        return result ;
    }
    
    public static boolean isValidEncoded(String encoded){
        if (encoded == null || encoded.isEmpty()) {
            return false;
        }

        char[] chars = encoded.toCharArray();
        int i = 0;

        while (i < chars.length) {
            
            if (!Character.isUpperCase(chars[i])) {
                return false;
            }
            i++;

            
            if (i >= chars.length || !Character.isDigit(chars[i]) || chars[i] == '0') {
                return false;
            }
            i++;

            
            if (i < chars.length && Character.isDigit(chars[i])) {
                i++;

                
                if (i < chars.length && Character.isDigit(chars[i])) {
                    return false;
                }
            }
        }

        return true;
        
    }
    
    public static String decompress(String encoded){
        char[] chars = encoded.toCharArray();
        String result = "";
        int i = 0;

        while (i < chars.length) {
            char letter = chars[i];
            i++;

            // Ambil digit pertama
            int count = chars[i] - '0';
            i++;

            // Jika ada digit kedua, gabungkan jadi nombor dua digit
            if (i < chars.length && Character.isDigit(chars[i])) {
                count = (count * 10) + (chars[i] - '0');
                i++;
            }

            // Ulang huruf mengikut bilangan count
            for (int j = 0; j < count; j++) {
                result += letter;
            }
        }

        return result;
    }

    public static void main(String[] args) {
        
        Scanner in = new Scanner(System.in);
        
        while(true){
            System.out.println("""
                               =============================================
                               1. Compress
                               2. Decompress
                               0. Exit
                               ==============================================
                               """);
            System.out.print("ENTER CHOICE : ");
            int option = in.nextInt();
            in.nextLine();
            
            switch(option) {
                case 1 : 
                    System.out.println("ENTER MESSAGE :");
                    String message = in.nextLine();
                    System.out.println("Compressed message: " + compress(message));
                    break;
                case 2 : 
                    System.out.println("ENTER ENCODED MESSAGE :");
                    String encoded = in.nextLine();
                    if(!isValidEncoded(encoded)) System.out.println("INVALID ENCODED MESSAGE");
                    else {
                        System.out.println("Decompressed message: " + decompress(encoded));
                    }
                    break;
                case 0 :
                    in.close();
                    return;
                    
                default : 
                    System.out.println("ENTER A VALID CHOICE");
            }
        }
    }
}